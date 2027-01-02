package ec.edu.uce.meditrack.audit.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ec.edu.uce.meditrack.audit.TestcontainersConfiguration;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;

/**
 * The whole service against a real Kafka and a real PostgreSQL: the events of the topic reach the
 * trail, the same event read twice is recorded once, and a message it cannot read does not hold
 * back the ones behind it.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class AuditEventConsumerTest {

    // The 3.9 image does not start with this Testcontainers (the same as in MS-03)
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0");
    private static final String TOPIC = "referrals-" + UUID.randomUUID();

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) throws Exception {
        KAFKA.start();
        try (Admin admin = Admin.create(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(TOPIC, 1, (short) 1))).all().get();
        }
        registry.add("meditrack.audit.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("meditrack.audit.group-id", () -> "group-" + UUID.randomUUID());
        registry.add("meditrack.audit.sources[0].topic", () -> TOPIC);
        registry.add("meditrack.audit.sources[0].service", () -> "ms03");
        registry.add("meditrack.audit.sources[0].resource-type", () -> "referral");
    }

    @Test
    void theSameEventReadTwiceIsRecordedOnceAndAMessageItCannotReadIsSkipped() {
        UUID referral = UUID.randomUUID();
        UUID submitted = UUID.randomUUID();
        UUID received = UUID.randomUUID();
        // The same event twice (as after a restart of MS-03), a broken message and then another event
        send(referral, event(submitted, "ReferralSubmitted", referral, "sub-p1", "ORIGINATING_PHYSICIAN"));
        send(referral, "this is not json");
        send(referral, event(submitted, "ReferralSubmitted", referral, "sub-p1", "ORIGINATING_PHYSICIAN"));
        send(referral, event(received, "ReferralReceived", referral, "sub-r1", "RECEIVING_COORDINATOR"));

        // The last event is in order behind the others, so once it is recorded all were read
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(count("source_event_id = ?", received)).isEqualTo(1));

        assertThat(count("source_event_id = ?", submitted)).isEqualTo(1);
        List<Map<String, Object>> trail = jdbc.queryForList("SELECT action, actor_subject, actor_role,"
                + " resource_type FROM audit_records WHERE resource_id = ? ORDER BY occurred_at, id",
                referral.toString());
        assertThat(trail).extracting(row -> row.get("action"))
                .containsExactly("REFERRAL_SUBMITTED", "REFERRAL_RECEIVED");
        assertThat(trail).extracting(row -> row.get("actor_role"))
                .containsExactly("ORIGINATING_PHYSICIAN", "RECEIVING_COORDINATOR");
    }

    private int count(String condition, UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_records WHERE " + condition,
                Integer.class, eventId);
    }

    private static String event(UUID eventId, String type, UUID referral, String actor, String role) {
        return """
                {"event_id":"%s","event_type":"%s","aggregate_id":"%s","version":1,
                 "timestamp_utc":"2026-12-31T10:00:00Z","correlation_id":"test","schema_version":"1",
                 "payload":{"referral_id":"%s","summary":"Fracture","actor_subject":"%s","actor_role":"%s"}}
                """.formatted(eventId, type, referral, referral, actor, role);
    }

    private static void send(UUID key, String message) {
        Properties settings = new Properties();
        settings.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        settings.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        settings.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(settings)) {
            producer.send(new ProducerRecord<>(TOPIC, key.toString(), message)).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
