package ec.edu.uce.meditrack.tracking.adapters.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ec.edu.uce.meditrack.tracking.TestcontainersConfiguration;
import java.time.Duration;
import java.time.OffsetDateTime;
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
 * The whole service against a real Kafka and a real PostgreSQL: real events of MS-03 move the
 * referral to its new stage, and a message it cannot read or an event that changes no stage does not
 * hold back the ones behind it.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class ReferralEventConsumerTest {

    // The 3.9 image does not start with this Testcontainers (the same as in MS-03 and MS-09)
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
        registry.add("meditrack.tracking.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("meditrack.tracking.group-id", () -> "group-" + UUID.randomUUID());
        registry.add("meditrack.tracking.topic", () -> TOPIC);
    }

    @Test
    void aSubmittedThenReceivedReferralIsKeptAsReceivedSinceTheReceipt() {
        UUID referral = UUID.randomUUID();
        UUID received = UUID.randomUUID();
        send(referral, event(UUID.randomUUID(), "ReferralSubmitted", referral, "SUBMITTED", "2027-01-02T10:00:00Z"));
        send(referral, "this is not json");
        send(referral, """
                {"event_id":"%s","event_type":"ReceiptOverdue","aggregate_id":"%s","version":1,
                 "timestamp_utc":"2027-01-02T10:02:00Z","correlation_id":"test","schema_version":"1",
                 "payload":{"referral_id":"%s","version":1}}
                """.formatted(UUID.randomUUID(), referral, referral));
        send(referral, event(received, "ReferralReceived", referral, "RECEIVED", "2027-01-02T10:05:00Z"));

        // The receipt is in order behind the others, so once it is applied all were read. A list, not
        // one value: the row may not exist yet at the first look, and that must not end the wait
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(jdbc.queryForList("SELECT last_event_id FROM referral_tracking WHERE referral_id = ?",
                        UUID.class, referral)).containsExactly(received));

        Map<String, Object> row = jdbc.queryForMap("SELECT version, stage, waiting_since, destination_facility_id"
                + " FROM referral_tracking WHERE referral_id = ?", referral);
        assertThat(row.get("stage")).isEqualTo("RECEIVED");
        assertThat(row.get("version")).isEqualTo(1);
        assertThat(row.get("destination_facility_id")).isEqualTo("hosp-destination");
        assertThat(jdbc.queryForObject("SELECT waiting_since FROM referral_tracking WHERE referral_id = ?",
                OffsetDateTime.class, referral).toInstant()).hasToString("2027-01-02T10:05:00Z");
    }

    private static String event(UUID eventId, String type, UUID referral, String status, String at) {
        return """
                {"event_id":"%s","event_type":"%s","aggregate_id":"%s","version":1,
                 "timestamp_utc":"%s","correlation_id":"test","schema_version":"1",
                 "payload":{"referral_id":"%s","patient_id":"PAT-1","origin_facility_id":"hosp-origin",
                  "destination_facility_id":"hosp-destination","referral_type":"INTERNAL","status":"%s",
                  "version":1,"physician_subject":"sub-p1","summary":"Fracture",
                  "submitted_at":"2027-01-02T10:00:00Z","receipt_deadline":"2027-01-03T10:00:00Z",
                  "actor_subject":"sub-p1","actor_role":"ORIGINATING_PHYSICIAN"}}
                """.formatted(eventId, type, referral, at, referral, status);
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
