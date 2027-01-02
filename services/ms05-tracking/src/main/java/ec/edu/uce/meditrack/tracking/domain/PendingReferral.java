package ec.edu.uce.meditrack.tracking.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.UUID;

/**
 * One line of the list of a receiving coordinator: a referral that waits for their facility, with
 * its deadline and whether it already passed. It holds no clinical data.
 *
 * @param referralId the id of the referral in MS-03
 * @param stage {@link Stage#SUBMITTED} (waits for the receipt) or {@link Stage#RECEIVED} (waits for
 *     the review)
 * @param waitingSince when the referral entered this stage
 * @param deadline when the limit of the stage ends
 * @param elapsedHours whole hours it has waited so far
 * @param overdue true once the deadline has passed
 * @param originFacilityId the facility that sent it
 */
public record PendingReferral(
        UUID referralId,
        Stage stage,
        Instant waitingSince,
        Instant deadline,
        long elapsedHours,
        boolean overdue,
        String originFacilityId) {

    /**
     * The most urgent first: the earliest deadline. An overdue referral has a deadline in the past,
     * so every overdue one comes before the ones still in time, and the oldest overdue is first.
     */
    public static final Comparator<PendingReferral> MOST_URGENT_FIRST =
            Comparator.comparing(PendingReferral::deadline).thenComparing(PendingReferral::referralId);

    /** The line of a referral that waits in one of the stages of the policy, seen at {@code now}. */
    public static PendingReferral of(TrackedReferral referral, DeadlinePolicy policy, Instant now) {
        Instant deadline = referral.waitingSince().plus(policy.limitOf(referral.stage()));
        long elapsed = Math.max(0, Duration.between(referral.waitingSince(), now).toHours());
        return new PendingReferral(referral.referralId(), referral.stage(), referral.waitingSince(), deadline,
                elapsed, !now.isBefore(deadline), referral.originFacilityId());
    }
}
