package ec.edu.uce.meditrack.referrals.ports.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The events waiting to be published. It is used inside one transaction, the round of the relay.
 */
public interface OutboxRelayStore {

    /**
     * Takes the right to relay for the transaction that is open. With several running tasks only one
     * gets it, so no event is published twice at the same time and the events of a referral leave in
     * order.
     *
     * @return false if another task is relaying now
     */
    boolean claimRound();

    /**
     * Events whose next attempt is due, oldest first. A referral appears at most once, with its oldest
     * pending event, so the events of one referral never overtake each other.
     */
    List<PendingEvent> findDue(Instant now, int limit);

    /** Records that the broker confirmed the event. */
    void markPublished(UUID eventId, Instant publishedAt);

    /**
     * Records a failed publication.
     *
     * @param nextAttemptAt when to try again
     * @param giveUp whether no more attempts will be made
     * @param reason short description of the failure, never the payload
     */
    void markFailed(UUID eventId, int attempts, Instant nextAttemptAt, boolean giveUp, String reason);
}
