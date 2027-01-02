package ec.edu.uce.meditrack.tracking.application;

import ec.edu.uce.meditrack.tracking.domain.DeadlinePolicy;
import ec.edu.uce.meditrack.tracking.domain.PendingReferral;
import ec.edu.uce.meditrack.tracking.ports.in.ListPendingReferrals;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * The list of a receiving coordinator, read from the view of MS-05 (the query side of CQRS): it never
 * asks MS-03. The same policy as the deadline check decides the deadline, so the list and the alerts
 * always agree.
 */
public final class ListPendingReferralsService implements ListPendingReferrals {

    private final ReferralTrackingStore tracking;
    private final DeadlinePolicy policy;
    private final Clock clock;

    public ListPendingReferralsService(ReferralTrackingStore tracking, DeadlinePolicy policy, Clock clock) {
        this.tracking = tracking;
        this.policy = policy;
        this.clock = clock;
    }

    @Override
    public List<PendingReferral> pendingAt(String destinationFacilityId) {
        Objects.requireNonNull(destinationFacilityId, "destinationFacilityId");
        Instant now = clock.instant();
        return tracking.findWaitingAt(destinationFacilityId, policy.waitingStages(), MAX_LINES).stream()
                .map(referral -> PendingReferral.of(referral, policy, now))
                .sorted(PendingReferral.MOST_URGENT_FIRST)
                .toList();
    }
}
