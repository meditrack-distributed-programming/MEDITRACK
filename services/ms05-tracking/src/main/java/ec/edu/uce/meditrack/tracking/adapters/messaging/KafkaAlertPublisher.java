package ec.edu.uce.meditrack.tracking.adapters.messaging;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.ports.out.AlertDeliveryException;
import ec.edu.uce.meditrack.tracking.ports.out.AlertPublisher;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Sends each alert as a DeadlineExceeded event (contract {@code events/deadline-exceeded.schema.json})
 * with the same envelope as the events of MS-03 and the referral id as the key, so the alerts of one
 * referral keep their order. It waits for the confirmation of all the replicas, for at most the send
 * timeout. The producer is created at the first alert, so a broker that is not reachable yet does not
 * stop MS-05 from starting.
 */
class KafkaAlertPublisher implements AlertPublisher, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(KafkaAlertPublisher.class);
    static final String EVENT_TYPE = "DeadlineExceeded";

    private final MessagingProperties properties;
    private final JsonMapper json;
    private Producer<String, String> producer;

    KafkaAlertPublisher(MessagingProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
    }

    @Override
    public void publish(DeadlineAlert alert) {
        if (!properties.configured()) {
            throw new AlertDeliveryException("Kafka is not configured", null);
        }
        ProducerRecord<String, String> record = new ProducerRecord<>(
                properties.deadlinesTopic(), alert.referralId().toString(), toEvent(alert));
        record.headers().add("event_id", alert.eventId().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add("event_type", EVENT_TYPE.getBytes(StandardCharsets.UTF_8));
        try {
            producer().send(record).get(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AlertDeliveryException("Interrupted while waiting for Kafka", e);
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            throw new AlertDeliveryException("Kafka did not confirm the alert: " + e.getClass().getSimpleName(), e);
        }
        log.atInfo().addKeyValue("event", "deadline_exceeded_published")
                .addKeyValue("referral_id", alert.referralId())
                .addKeyValue("version", alert.version())
                .addKeyValue("stage", alert.stage())
                .addKeyValue("source_event_id", alert.eventId())
                .log("A DeadlineExceeded event was published");
    }

    /** The envelope of the MediTrack events; the payload has ids and times only, no patient data. */
    String toEvent(DeadlineAlert alert) {
        ObjectNode payload = json.createObjectNode()
                .put("referral_id", alert.referralId().toString())
                .put("version", alert.version())
                .put("stage", alert.stage().name())
                .put("waiting_since", alert.waitingSince().toString())
                .put("deadline", alert.deadline().toString())
                .put("hours_overdue", alert.hoursOverdue())
                .put("origin_facility_id", alert.originFacilityId())
                .put("destination_facility_id", alert.destinationFacilityId())
                .put("physician_subject", alert.physicianSubject());
        ObjectNode envelope = json.createObjectNode()
                .put("event_id", alert.eventId().toString())
                .put("event_type", EVENT_TYPE)
                .put("aggregate_id", alert.referralId().toString())
                .put("version", alert.version())
                .put("timestamp_utc", alert.raisedAt().toString())
                // The request of the last event of the referral, so the alert is followed with it
                .put("correlation_id", alert.correlationId() != null ? alert.correlationId() : alert.eventId().toString())
                .put("schema_version", "1");
        envelope.set("payload", payload);
        return json.writeValueAsString(envelope);
    }

    private synchronized Producer<String, String> producer() {
        if (producer == null) {
            long timeout = properties.sendTimeout().toMillis();
            Properties settings = new Properties();
            settings.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.bootstrapServers());
            settings.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            settings.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            // A confirmed alert is on every replica, and a retry inside the producer never duplicates it
            settings.put(ProducerConfig.ACKS_CONFIG, "all");
            settings.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");
            // Time budget: the whole send, the wait for the metadata and each request
            settings.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, (int) timeout);
            settings.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, (int) Math.max(1000, timeout / 2));
            settings.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, (int) timeout);
            settings.put(ProducerConfig.LINGER_MS_CONFIG, 0);
            producer = new KafkaProducer<>(settings);
        }
        return producer;
    }

    @Override
    public synchronized void close() {
        if (producer != null) {
            producer.close(Duration.ofSeconds(2));
        }
    }
}
