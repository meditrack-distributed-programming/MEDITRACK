package ec.edu.uce.meditrack.referrals.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * One line of the timeline of a referral. Entries are only added, never changed or removed.
 *
 * @param fromStatus status before the action, or null for the first submission
 * @param reason why the referral was returned; null for every other action
 */
public record HistoryEntry(
        HistoryAction action,
        ReferralStatus fromStatus,
        ReferralStatus toStatus,
        int version,
        String actorSubject,
        ActorRole actorRole,
        FacilityId facilityId,
        String reason,
        Instant occurredAt) {

    public HistoryEntry {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(toStatus, "toStatus");
        Objects.requireNonNull(actorSubject, "actorSubject");
        Objects.requireNonNull(actorRole, "actorRole");
        Objects.requireNonNull(facilityId, "facilityId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (version < 1) {
            throw new InvalidReferralException("The version starts at 1");
        }
    }
}
