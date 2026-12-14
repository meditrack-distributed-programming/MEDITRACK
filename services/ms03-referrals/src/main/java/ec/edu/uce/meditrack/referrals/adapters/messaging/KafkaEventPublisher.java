package ec.edu.uce.meditrack.referrals.adapters.messaging;

import ec.edu.uce.meditrack.referrals.ports.out.EventDeliveryException;
import ec.edu.uce.meditrack.referrals.ports.out.EventPublisher;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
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

/**
 * Sends each event to the topic with the referral id as key, so the events of one referral go to the
 * same partition and keep their order. It waits for the confirmation of all the replicas, for at
 * most the send timeout. The producer is created at the first event, so a broker that is not
 * reachable yet does not stop MS-03 from starting.
 */
final class KafkaEventPublisher implements EventPublisher, AutoCloseable {

    private final MessagingProperties properties;
    private Producer<String, String> producer;

    KafkaEventPublisher(MessagingProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean enabled() {
        return properties.configured();
    }

    @Override
    public void publish(PendingEvent event) {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(properties.topic(), event.aggregateId().toString(), event.payload());
        record.headers().add("event_id", event.id().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add("event_type", event.type().getBytes(StandardCharsets.UTF_8));
        try {
            producer().send(record).get(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EventDeliveryException("Interrupted while waiting for Kafka", e);
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            // The reason names the kind of failure only: a message could repeat the payload
            throw new EventDeliveryException(
                    "Kafka did not confirm the event: " + e.getClass().getSimpleName(), e);
        }
    }

    private synchronized Producer<String, String> producer() {
        if (producer == null) {
            long timeout = properties.sendTimeout().toMillis();
            Properties settings = new Properties();
            settings.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.bootstrapServers());
            settings.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            settings.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            // A confirmed event is on every replica, and a retry inside the producer never duplicates it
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
