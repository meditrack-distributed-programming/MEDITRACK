package ec.edu.uce.meditrack.tracking.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.domain.DeadlinePolicy;
import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import ec.edu.uce.meditrack.tracking.ports.in.CheckDeadlines.CheckResult;
import ec.edu.uce.meditrack.tracking.ports.out.AlertDeliveryException;
import ec.edu.uce.meditrack.tracking.ports.out.AlertPublisher;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The deadline rule with 72 hours per stage, without Kafka or a database. Each check runs at the time
 * the test gives, so 72 hours pass in no time.
 */
class CheckDeadlinesServiceTest {

    private static final Instant T = Instant.parse("2027-01-02T10:00:00Z");
    private static final DeadlinePolicy POLICY = new DeadlinePolicy(Duration.ofHours(72), Duration.ofHours(72));

    private final InMemoryTracking store = new InMemoryTracking();
    private final RecordingPublisher broker = new RecordingPublisher();

    @Test
    void aReferralReceivedInTimeButNotReviewedGetsOneAlertForTheReceivedStage() {
        UUID referral = UUID.randomUUID();
        // Received 10 hours after the submission: its receipt was in time, its review is due at T+82h
        store.save(state(referral, Stage.RECEIVED, T.plus(hours(10))));

        assertThat(checkAt(T.plus(hours(80))).raised()).isZero();
        checkAt(T.plus(hours(83)));
        checkAt(T.plus(hours(90)));

        assertThat(broker.sent).singleElement().satisfies(alert -> {
            assertThat(alert.stage()).isEqualTo(Stage.RECEIVED);
            assertThat(alert.deadline()).isEqualTo(T.plus(hours(82)));
            assertThat(alert.destinationFacilityId()).isEqualTo("hosp-destination");
        });
    }

    @Test
    void aReferralHandledInTimeGetsNoAlert() {
        // Accepted before its deadlines: accepting does not wait for the destination any more
        store.save(state(UUID.randomUUID(), Stage.ACCEPTED, T.plus(hours(2))));
        // Submitted 50 hours before the check: still inside its 72 hours
        store.save(state(UUID.randomUUID(), Stage.SUBMITTED, T.plus(hours(150))));

        CheckResult result = checkAt(T.plus(hours(200)));

        assertThat(result.raised()).isZero();
        assertThat(broker.sent).isEmpty();
    }

    @Test
    void anAlertTheBrokerDidNotTakeIsSentOnceAtTheNextCheck() {
        store.save(state(UUID.randomUUID(), Stage.SUBMITTED, T));
        broker.down = true;

        CheckResult failed = checkAt(T.plus(hours(73)));
        assertThat(failed.raised()).isEqualTo(1);
        assertThat(failed.published()).isZero();
        assertThat(failed.deliveryFailed()).isTrue();

        broker.down = false;
        CheckResult retried = checkAt(T.plus(hours(74)));
        CheckResult nothingLeft = checkAt(T.plus(hours(75)));

        assertThat(retried.raised()).isZero();
        assertThat(retried.published()).isEqualTo(1);
        assertThat(nothingLeft.published()).isZero();
        // The copy that is sent is the alert recorded at the first check, with the same event id
        assertThat(broker.sent).singleElement()
                .extracting(DeadlineAlert::eventId).isEqualTo(store.alerts.getFirst().eventId());
    }

    private CheckResult checkAt(Instant now) {
        return new CheckDeadlinesService(store, store, broker, POLICY, Clock.fixed(now, ZoneOffset.UTC),
                UUID::randomUUID).check();
    }

    private static TrackedReferral state(UUID referral, Stage stage, Instant since) {
        return new TrackedReferral(referral, 1, stage, since, "hosp-origin", "hosp-destination", "sub-p1",
                UUID.randomUUID(), "test");
    }

    private static Duration hours(long hours) {
        return Duration.ofHours(hours);
    }

    /** Keeps what it sends, or fails while it is down. */
    private static final class RecordingPublisher implements AlertPublisher {

        final List<DeadlineAlert> sent = new ArrayList<>();
        boolean down;

        @Override
        public void publish(DeadlineAlert alert) {
            if (down) {
                throw new AlertDeliveryException("The broker is down", null);
            }
            sent.add(alert);
        }
    }
}
