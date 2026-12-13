package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.query.ReferralChange;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Builds the read model: it reads the topic of the referral events and applies each one to
 * OpenSearch. It is the only writer of the read model.
 *
 * <p><b>Following the topic.</b> A consumer group reads the messages in order (the events of one
 * referral are in one partition) and commits its position only after OpenSearch accepted the whole
 * batch. If the service stops half way, the batch is read again; that is harmless because applying an
 * event twice changes nothing. If OpenSearch fails, the consumer is closed and a new one starts from
 * the committed position after a pause, so no event is skipped.
 *
 * <p><b>Skipped messages.</b> A message that cannot be read (not JSON, a missing field) is logged by
 * its partition and offset and skipped. It would fail again at every attempt and hold back every
 * event behind it. Its content is never logged.
 *
 * <p><b>Rebuilding.</b> Reads the whole topic from the start into a new index and then moves the
 * alias to it. It runs in the same thread before the projector follows the topic again, so nothing
 * writes to the read model in the meantime; the events that arrive while it runs are applied
 * afterwards. It is for a read model that was lost or has a new mapping, and it can only rebuild what
 * the topic still keeps (seven days).
 */
class ReferralProjector implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ReferralProjector.class);
    private static final Duration PAUSE_AFTER_FAILURE = Duration.ofSeconds(5);

    private final ReadModelProperties properties;
    private final OpenSearchReferralReadStore store;
    private final ReadModelIndexes indexes;
    private final ReferralEventParser parser;
    private volatile boolean stopped = true;
    private Thread thread;

    ReferralProjector(ReadModelProperties properties, OpenSearchReferralReadStore store,
            ReadModelIndexes indexes, ReferralEventParser parser) {
        this.properties = properties;
        this.store = store;
        this.indexes = indexes;
        this.parser = parser;
    }

    // --- life of the thread

    @Override
    public synchronized void start() {
        if (!properties.projectorConfigured()) {
            log.atInfo().addKeyValue("event", "read_model_projector_disabled")
                    .log("OpenSearch or Kafka is not configured: the read model is not built");
            return;
        }
        stopped = false;
        thread = new Thread(this::run, "read-model-projector");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public synchronized void stop() {
        stopped = true;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
    }

    @Override
    public boolean isRunning() {
        return !stopped;
    }

    private void run() {
        boolean rebuild = properties.rebuildOnStart();
        while (!stopped) {
            try {
                indexes.ensureAlias();
                if (rebuild) {
                    rebuild();
                    rebuild = false;
                }
                follow();
            } catch (RuntimeException e) {
                if (stopped) {
                    return;
                }
                log.atWarn().addKeyValue("event", "read_model_projector_failed")
                        .addKeyValue("error", e.getClass().getSimpleName())
                        .log("The projector failed; it starts again from the last committed position");
                pause();
            }
        }
    }

    private void pause() {
        try {
            Thread.sleep(PAUSE_AFTER_FAILURE.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // --- following the topic

    private void follow() {
        try (KafkaConsumer<String, String> consumer = consumer(properties.groupId())) {
            consumer.subscribe(List.of(properties.topic()));
            while (!stopped) {
                var records = consumer.poll(Duration.ofMillis(500));
                for (ConsumerRecord<String, String> record : records) {
                    apply(record, indexes.alias());
                }
                if (!records.isEmpty()) {
                    consumer.commitSync();
                }
            }
        }
    }

    // --- rebuilding

    /** Reads the whole topic into a new index and makes the queries read from it. */
    void rebuild() {
        String index = indexes.createIndex();
        try (KafkaConsumer<String, String> consumer = consumer(null)) {
            List<TopicPartition> partitions = consumer.partitionsFor(properties.topic()).stream()
                    .map(info -> new TopicPartition(info.topic(), info.partition())).toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            // The end that exists now: what arrives later is applied when the projector follows the topic
            Map<TopicPartition, Long> end = consumer.endOffsets(partitions);
            while (partitions.stream().anyMatch(p -> consumer.position(p) < end.get(p))) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofSeconds(1))) {
                    apply(record, index);
                }
            }
            indexes.switchTo(index);
            log.atInfo().addKeyValue("event", "read_model_rebuilt")
                    .log("The read model was rebuilt from the topic");
        } catch (RuntimeException e) {
            try {
                indexes.drop(index);
            } catch (RuntimeException ignored) {
                // The index of a failed rebuild is garbage; the next rebuild creates another one
            }
            throw e;
        }
    }

    private void apply(ConsumerRecord<String, String> record, String index) {
        Optional<ReferralChange> change;
        try {
            change = parser.parse(record.value());
        } catch (RuntimeException e) {
            log.atWarn().addKeyValue("event", "read_model_message_skipped")
                    .addKeyValue("partition", record.partition())
                    .addKeyValue("offset", record.offset())
                    .addKeyValue("error", e.getClass().getSimpleName())
                    .log("A message of the topic cannot be read and was skipped");
            return;
        }
        change.ifPresent(c -> store.apply(index, c));
    }

    private KafkaConsumer<String, String> consumer(String groupId) {
        Properties settings = new Properties();
        settings.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.bootstrapServers());
        if (groupId != null) {
            settings.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        }
        settings.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        settings.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        // The position is committed by hand, after OpenSearch accepted the events
        settings.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        // A group that never committed starts at the beginning, so the first start builds everything
        settings.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        settings.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 100);
        return new KafkaConsumer<>(settings);
    }
}
