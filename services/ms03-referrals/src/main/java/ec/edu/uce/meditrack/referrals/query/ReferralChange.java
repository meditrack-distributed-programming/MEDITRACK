package ec.edu.uce.meditrack.referrals.query;

import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import java.util.Objects;
import java.util.UUID;

/**
 * What one event of a referral changes in the read model: the whole state after the change and one
 * more line of the timeline.
 *
 * @param eventId the id of the event; a line of the timeline is added once for each event id
 * @param state the referral after the change; {@code updatedAt} is the moment of the event
 * @param entry the line of the timeline that the event adds
 */
public record ReferralChange(UUID eventId, ReferralView state, HistoryEntry entry) {

    public ReferralChange {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(entry, "entry");
    }
}
