package ec.edu.uce.meditrack.tracking.application;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.domain.DeadlinePolicy;
import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import ec.edu.uce.meditrack.tracking.ports.in.CheckDeadlines;
import ec.edu.uce.meditrack.tracking.ports.out.AlertDeliveryException;
import ec.edu.uce.meditrack.tracking.ports.out.AlertPublisher;
import ec.edu.uce.meditrack.tracking.ports.out.DeadlineAlerts;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The deadline check, in two steps:
 *
 * <ol>
 *   <li><b>Raise.</b> For each stage that waits, the referrals past their limit get an alert. The
 *       store keeps one alert per referral, version and stage, so running the check many times, or
 *       on two replicas, raises it once.
 *   <li><b>Send.</b> The alerts not sent yet are booked for a short time and sent one by one. If the
 *       channel fails, the rest stay pending and the next check sends them (a small outbox), always
 *       with the same event id, so a receiver that sees it twice can ignore the copy.
 * </ol>
 */
public final class CheckDeadlinesService implements CheckDeadlines {

    /** How many alerts one check raises or sends at most. */
    static final int BATCH = 50;

    /** How long a replica keeps its booking of pending alerts. */
    static final Duration LEASE = Duration.ofSeconds(30);

    private final ReferralTrackingStore tracking;
    private final DeadlineAlerts alerts;
    private final AlertPublisher publisher;
    private final DeadlinePolicy policy;
    private final Clock clock;
    private final Supplier<UUID> ids;

    public CheckDeadlinesService(ReferralTrackingStore tracking, DeadlineAlerts alerts, AlertPublisher publisher,
            DeadlinePolicy policy, Clock clock, Supplier<UUID> ids) {
        this.tracking = tracking;
        this.alerts = alerts;
        this.publisher = publisher;
        this.policy = policy;
        this.clock = clock;
        this.ids = ids;
    }

    @Override
    public CheckResult check() {
        Instant now = clock.instant();
        int raised = raiseDue(now);
        int published = 0;
        boolean deliveryFailed = false;
        for (DeadlineAlert alert : alerts.claimPending(now, LEASE, BATCH)) {
            try {
                publisher.publish(alert);
            } catch (AlertDeliveryException e) {
                // The channel is down: the others would fail too. They stay pending for the next check
                deliveryFailed = true;
                break;
            }
            alerts.markPublished(alert.eventId(), now);
            published++;
        }
        return new CheckResult(raised, published, deliveryFailed);
    }

    private int raiseDue(Instant now) {
        int raised = 0;
        for (Stage stage : policy.waitingStages()) {
            Duration limit = policy.limitOf(stage);
            for (TrackedReferral referral : tracking.findOverdueWithoutAlert(stage, now.minus(limit), BATCH)) {
                if (alerts.add(DeadlineAlert.raise(referral, limit, ids.get(), now))) {
                    raised++;
                }
            }
        }
        return raised;
    }
}
