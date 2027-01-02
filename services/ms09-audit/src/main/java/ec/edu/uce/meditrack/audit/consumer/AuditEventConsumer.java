package ec.edu.uce.meditrack.audit.consumer;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import ec.edu.uce.meditrack.audit.service.AuditTrailService;
import java.time.Duration;
import java.util.Properties;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Reads the audited topics and adds each event to the trail. It is the only writer of the trail.
 *
 * <p><b>Following the topics.</b> A consumer group of its own reads the messages in order and commits
 * its position only after the whole batch is in the database. If the service stops half way, the
 * batch is read again; that is harmless, because an event that is already recorded is not added
 * twice. If the database fails, the consumer is closed and a new one starts from the committed
 * position after a pause, so no event is lost.
 *
 * <p><b>Skipped messages.</b> A message that cannot be read (not JSON, a missing field) is logged by
 * its topic, partition and offset and skipped. It would fail again at every attempt and hold back
 * every event behind it. Its content is never logged.
 */
class AuditEventConsumer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(AuditEventConsumer.class);
    private static final Duration PAUSE_AFTER_FAILURE = Duration.ofSeconds(5);

    private final AuditConsumerProperties properties;
    private final AuditTrailService trail;
    private final AuditEventParser parser;
    private volatile boolean stopped = true;
    private Thread thread;

    AuditEventConsumer(AuditConsumerProperties properties, AuditTrailService trail, AuditEventParser parser) {
        this.properties = properties;
        this.trail = trail;
        this.parser = parser;
    }

    // --- life of the thread

    @Override
    public synchronized void start() {
        if (!properties.configured()) {
            log.atInfo().addKeyValue("event", "audit_consumer_disabled")
                    .log("Kafka is not configured: no event is recorded");
            return;
        }
        stopped = false;
        thread = new Thread(this::run, "audit-consumer");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Lets the thread finish by itself: it sees the flag after the current poll (half a second at
     * most) and closes the consumer cleanly, leaving its group. Interrupting it during the close
     * would make Kafka log errors at every shutdown. It is interrupted only if it is still in the
     * pause after a failure.
     */
    @Override
    public synchronized void stop() {
        stopped = true;
        if (thread != null) {
            try {
                thread.join(3000);
                if (thread.isAlive()) {
                    thread.interrupt();
                }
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
        while (!stopped) {
            try {
                follow();
            } catch (RuntimeException e) {
                if (stopped) {
                    return;
                }
                log.atWarn().addKeyValue("event", "audit_consumer_failed")
                        .addKeyValue("error", e.getClass().getSimpleName())
                        .log("The consumer failed; it starts again from the last committed position");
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

    // --- following the topics

    private void follow() {
        try (KafkaConsumer<String, String> consumer = consumer()) {
            consumer.subscribe(properties.topics());
            while (!stopped) {
                var records = consumer.poll(Duration.ofMillis(500));
                for (ConsumerRecord<String, String> record : records) {
                    apply(record);
                }
                if (!records.isEmpty()) {
                    consumer.commitSync();
                }
            }
        }
    }

    private void apply(ConsumerRecord<String, String> message) {
        AuditRecord record;
        try {
            record = parser.parse(message.value(), properties.sourceOf(message.topic()));
        } catch (RuntimeException e) {
            log.atWarn().addKeyValue("event", "audit_message_skipped")
                    .addKeyValue("topic", message.topic())
                    .addKeyValue("partition", message.partition())
                    .addKeyValue("offset", message.offset())
                    .addKeyValue("error", e.getClass().getSimpleName())
                    .log("A message cannot be read and was skipped");
            return;
        }
        // A failure of the database is not skipped: it stops the batch before the commit
        trail.record(record);
    }

    private KafkaConsumer<String, String> consumer() {
        Properties settings = new Properties();
        settings.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.bootstrapServers());
        settings.put(ConsumerConfig.GROUP_ID_CONFIG, properties.groupId());
        settings.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        settings.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        // The position is committed by hand, after the database accepted the events
        settings.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        // A group that never committed starts at the beginning, so the first start records everything
        // the topic still keeps
        settings.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        settings.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 100);
        return new KafkaConsumer<>(settings);
    }
}
