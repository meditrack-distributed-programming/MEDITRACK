package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ec.edu.uce.meditrack.referrals.TestContainers;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.query.ReferralDetailView;
import ec.edu.uce.meditrack.referrals.query.Viewer;
import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The projector against a real Kafka and a real OpenSearch: it fills the read model from the topic,
 * it is not held back by a message it cannot read, and a rebuild reads the topic again into a new
 * index. Each test has its own topic and its own alias.
 */
@Tag("functional")
class ReferralProjectorTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private final String topic = "referrals-" + UUID.randomUUID();
    private ReadModelProperties properties;
    private OpenSearchHttp http;
    private ReadModelIndexes indexes;
    private OpenSearchReferralReadStore store;
    private ReferralProjector projector;

    @BeforeEach
    void connect() {
        JsonMapper json = JsonMapper.builder().build();
        properties = new ReadModelProperties(
                TestContainers.openSearchUrl(), "t" + UUID.randomUUID().toString().replace("-", ""),
                TestContainers.kafkaServers(), topic, "group-" + UUID.randomUUID(), false,
                Duration.ofSeconds(5), Duration.ofSeconds(30),
                new CircuitBreakerSettings(10, 50, Duration.ofSeconds(30), 3, Duration.ofSeconds(2)));
        http = new OpenSearchHttp(properties, json);
        indexes = new ReadModelIndexes(http, json, properties.alias());
        store = new OpenSearchReferralReadStore(http, indexes);
        projector = new ReferralProjector(properties, store, indexes, new ReferralEventParser(json));
    }

    @AfterEach
    void stop() {
        projector.stop();
    }

    @Test
    void theReadModelIsFilledFromTheTopicAndAMessageItCannotReadDoesNotHoldItBack() {
        SampleReferral referral = SampleReferral.of("PAT-AAA-0001", "center-a", "hospital-b", "sub-p1", "Fracture");
        send(referral.id(), referral.submitted(T0));
        send(referral.id(), "this is not json");
        send(referral.id(), referral.received(T0.plusSeconds(60)));

        projector.start();

        // Until the projector creates the alias the read model answers 503, which is not a failure yet
        await().atMost(Duration.ofSeconds(60)).ignoreExceptions().untilAsserted(() -> {
            indexes.refresh();
            ReferralDetailView detail = store.findById(physician(), referral.id()).orElseThrow();
            assertThat(detail.referral().status()).isEqualTo(ReferralStatus.RECEIVED);
            assertThat(detail.history()).extracting(entry -> entry.action())
                    .containsExactly(HistoryAction.SUBMITTED, HistoryAction.RECEIVED);
        });
    }

    @Test
    void aRebuildReadsTheWholeTopicIntoANewIndexAndMovesTheAliasToIt() {
        SampleReferral first = SampleReferral.of("PAT-AAA-0001", "center-a", "hospital-b", "sub-p1", "Fracture");
        SampleReferral second = SampleReferral.of("PAT-BBB-0002", "center-a", "hospital-b", "sub-p1", "Dislocation");
        send(first.id(), first.submitted(T0));
        send(first.id(), first.received(T0.plusSeconds(60)));
        send(second.id(), second.submitted(T0.plusSeconds(120)));
        // A referral that is in the old index and not in the topic: the read model lost its truth
        SampleReferral ghost = SampleReferral.of("PAT-CCC-0003", "center-a", "hospital-b", "sub-p1", "Ghost");
        indexes.ensureAlias();
        String oldIndex = indexOfTheAlias();
        store.apply(new ReferralEventParser(JsonMapper.builder().build()).parse(ghost.submitted(T0)).orElseThrow());
        indexes.refresh();
        assertThat(store.findById(physician(), ghost.id())).isPresent();

        projector.rebuild();
        indexes.refresh();

        assertThat(indexOfTheAlias()).isNotEqualTo(oldIndex);
        assertThat(http.exists("/" + oldIndex)).isFalse();
        assertThat(store.findById(physician(), ghost.id())).isEmpty();
        assertThat(store.findById(physician(), first.id()).orElseThrow().history()).hasSize(2);
        assertThat(store.findById(physician(), second.id())).isPresent();
    }

    // --- helpers

    private void send(UUID key, String message) {
        Properties settings = new Properties();
        settings.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.bootstrapServers());
        settings.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        settings.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(settings)) {
            producer.send(new ProducerRecord<>(topic, key.toString(), message)).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The name of the index that the alias points to now. */
    private String indexOfTheAlias() {
        return http.call("GET", "/_alias/" + properties.alias(), null).propertyNames().iterator().next();
    }

    private static Viewer physician() {
        return new Viewer(Viewer.Role.ORIGINATING_PHYSICIAN, "sub-p1");
    }
}
