package ec.edu.uce.meditrack.referrals.adapters.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.ports.out.EventDeliveryException;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/** The publisher against a real Kafka broker in Docker. */
@Testcontainers
@Tag("functional")
class KafkaEventPublisherTest {

    // The 3.9 image does not start with this version of Testcontainers; the client does not notice
    @Container
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0");

    private static final CircuitBreakerSettings BREAKER =
            new CircuitBreakerSettings(10, 50, Duration.ofSeconds(30), 3, Duration.ofSeconds(2));

    @Test
    void anEventArrivesWithTheReferralIdAsKeyAndItsIdAndTypeAsHeaders() throws Exception {
        MessagingProperties properties =
                new MessagingProperties(KAFKA.getBootstrapServers(), "meditrack.referrals.v1", Duration.ofSeconds(10), BREAKER);
        PendingEvent event =
                new PendingEvent(UUID.randomUUID(), UUID.randomUUID(), "ReferralSubmitted", "{\"a\":1}", 0);

        try (KafkaEventPublisher publisher = new KafkaEventPublisher(properties)) {
            assertThat(publisher.enabled()).isTrue();
            publisher.publish(event);
        }

        ConsumerRecord<String, String> received = readOne("meditrack.referrals.v1");
        assertThat(received.key()).isEqualTo(event.aggregateId().toString());
        assertThat(received.value()).isEqualTo("{\"a\":1}");
        assertThat(header(received, "event_id")).isEqualTo(event.id().toString());
        assertThat(header(received, "event_type")).isEqualTo("ReferralSubmitted");
    }

    @Test
    void aBrokerThatDoesNotAnswerIsAFailedDeliveryAndNeverTheContentOfTheEvent() {
        MessagingProperties properties =
                new MessagingProperties("localhost:1", "meditrack.referrals.v1", Duration.ofSeconds(2), BREAKER);
        PendingEvent event = new PendingEvent(UUID.randomUUID(), UUID.randomUUID(), "ReferralSubmitted", "secret-payload", 0);

        try (KafkaEventPublisher publisher = new KafkaEventPublisher(properties)) {
            assertThatThrownBy(() -> publisher.publish(event))
                    .isInstanceOf(EventDeliveryException.class)
                    .hasMessageStartingWith("Kafka did not confirm the event")
                    .hasMessageNotContaining("secret-payload");
        }
    }

    private static ConsumerRecord<String, String> readOne(String topic) {
        Properties settings = new Properties();
        settings.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        settings.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        settings.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        settings.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        settings.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(settings)) {
            consumer.subscribe(List.of(topic));
            for (int i = 0; i < 20; i++) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    return record;
                }
            }
        }
        throw new AssertionError("No event arrived in the topic " + topic);
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
