package ec.edu.uce.meditrack.tracking.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The rule of the consumer, without Kafka or a database: only a newer state changes the view. */
class TrackReferralServiceTest {

    private static final UUID REFERRAL = UUID.randomUUID();

    private final InMemoryStore store = new InMemoryStore();
    private final TrackReferralService service = new TrackReferralService(store);

    @Test
    void theSameEventTwiceChangesNothing() {
        TrackedReferral submitted = state(1, Stage.SUBMITTED, "2027-01-02T10:00:00Z");

        assertThat(service.track(submitted)).isTrue();
        assertThat(service.track(submitted)).isFalse();

        assertThat(store.saves).isEqualTo(1);
        assertThat(store.find(REFERRAL)).contains(submitted);
    }

    @Test
    void anOlderEventDoesNotOverwriteANewerStageButANewVersionDoes() {
        TrackedReferral received = state(1, Stage.RECEIVED, "2027-01-02T10:05:00Z");
        service.track(received);

        // The submission of the same version, read again after a restart, comes from an earlier stage
        assertThat(service.track(state(1, Stage.SUBMITTED, "2027-01-02T10:00:00Z"))).isFalse();
        assertThat(store.find(REFERRAL).orElseThrow().stage()).isEqualTo(Stage.RECEIVED);

        // A resubmission starts version 2 at SUBMITTED: it is newer even though the stage is earlier
        TrackedReferral resubmitted = state(2, Stage.SUBMITTED, "2027-01-02T11:00:00Z");
        assertThat(service.track(resubmitted)).isTrue();
        assertThat(store.find(REFERRAL)).contains(resubmitted);
    }

    private static TrackedReferral state(int version, Stage stage, String since) {
        return new TrackedReferral(REFERRAL, version, stage, Instant.parse(since), "hosp-origin",
                "hosp-destination", UUID.randomUUID(), "test");
    }

    /** Keeps the view in a map, as the table would. */
    private static final class InMemoryStore implements ReferralTrackingStore {

        private final Map<UUID, TrackedReferral> rows = new HashMap<>();
        private int saves;

        @Override
        public Optional<TrackedReferral> find(UUID referralId) {
            return Optional.ofNullable(rows.get(referralId));
        }

        @Override
        public void save(TrackedReferral referral) {
            rows.put(referral.referralId(), referral);
            saves++;
        }
    }
}
