package ec.edu.uce.meditrack.tracking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole flow of MS-05 against a real Kafka and a real PostgreSQL: a referral that nobody received
 * in time produces exactly one DeadlineExceeded on the topic, although the check runs every half
 * second, and the event carries no patient data.
 */
@SpringBootTest(properties = {
        "meditrack.deadlines.submitted=1m",
        "meditrack.deadlines.check-every=500ms"})
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class DeadlineExceededFlowTest {

    // The 3.9 image does not start with this Testcontainers (the same as in MS-03 and MS-09)
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0");
    private static final String REFERRALS = "referrals-" + UUID.randomUUID();
    private static final String DEADLINES = "deadlines-" + UUID.randomUUID();

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) throws Exception {
        KAFKA.start();
        try (Admin admin = Admin.create(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(REFERRALS, 1, (short) 1), new NewTopic(DEADLINES, 1, (short) 1)))
                    .all().get();
        }
        registry.add("meditrack.tracking.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("meditrack.tracking.group-id", () -> "group-" + UUID.randomUUID());
        registry.add("meditrack.tracking.topic", () -> REFERRALS);
        registry.add("meditrack.tracking.deadlines-topic", () -> DEADLINES);
    }

    @Test
    void aReferralNotReceivedInTimeProducesExactlyOneDeadlineExceeded() {
        UUID referral = UUID.randomUUID();
        // Submitted ten minutes ago with a limit of one minute: already overdue
        send(referral, submitted(referral, Instant.now().minus(Duration.ofMinutes(10))));

        List<ConsumerRecord<String, String>> alerts = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = deadlinesConsumer()) {
            await().atMost(Duration.ofSeconds(60)).until(() -> {
                consumer.poll(Duration.ofMillis(500)).forEach(alerts::add);
                return !alerts.isEmpty();
            });
            // Many more checks run in these seconds; none may send a second alert
            long end = System.currentTimeMillis() + 4000;
            while (System.currentTimeMillis() < end) {
                consumer.poll(Duration.ofMillis(500)).forEach(alerts::add);
            }
        }

        assertThat(alerts).hasSize(1);
        assertThat(alerts.getFirst().key()).isEqualTo(referral.toString());
        JsonNode event = json.readTree(alerts.getFirst().value());
        assertThat(event.get("event_type").asString()).isEqualTo("DeadlineExceeded");
        assertThat(event.get("aggregate_id").asString()).isEqualTo(referral.toString());
        JsonNode payload = event.get("payload");
        assertThat(payload.get("stage").asString()).isEqualTo("SUBMITTED");
        assertThat(payload.get("destination_facility_id").asString()).isEqualTo("hosp-destination");
        assertThat(payload.get("physician_subject").asString()).isEqualTo("sub-p1");
        assertThat(payload.has("patient_id")).isFalse();
        assertThat(payload.has("summary")).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM deadline_alerts WHERE referral_id = ?"
                + " AND published_at IS NOT NULL", Integer.class, referral)).isEqualTo(1);
    }

    private static String submitted(UUID referral, Instant at) {
        return """
                {"event_id":"%s","event_type":"ReferralSubmitted","aggregate_id":"%s","version":1,
                 "timestamp_utc":"%s","correlation_id":"test","schema_version":"1",
                 "payload":{"referral_id":"%s","patient_id":"PAT-1","origin_facility_id":"hosp-origin",
                  "destination_facility_id":"hosp-destination","referral_type":"INTERNAL","status":"SUBMITTED",
                  "version":1,"physician_subject":"sub-p1","summary":"Fracture","submitted_at":"%s",
                  "receipt_deadline":"%s","actor_subject":"sub-p1","actor_role":"ORIGINATING_PHYSICIAN"}}
                """.formatted(UUID.randomUUID(), referral, at, referral, at, at.plus(Duration.ofHours(24)));
    }

    private static KafkaConsumer<String, String> deadlinesConsumer() {
        Properties settings = new Properties();
        settings.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        settings.put(ConsumerConfig.GROUP_ID_CONFIG, "reader-" + UUID.randomUUID());
        settings.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        settings.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        settings.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        KafkaConsumer<String, String> consumer = new KafkaConsumer<>(settings);
        consumer.subscribe(List.of(DEADLINES));
        return consumer;
    }

    private static void send(UUID key, String message) {
        Properties settings = new Properties();
        settings.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        settings.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        settings.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(settings)) {
            producer.send(new ProducerRecord<>(REFERRALS, key.toString(), message)).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
