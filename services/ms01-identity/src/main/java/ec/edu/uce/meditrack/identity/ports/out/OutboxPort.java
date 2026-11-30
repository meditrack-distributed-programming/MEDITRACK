package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The events waiting to be delivered. */
public interface OutboxPort {

    /** Pending events whose next attempt is due, oldest first. */
    List<OutboxEvent> findDue(Instant now, int limit);

    /** Records the delivery. Data that is only needed for the delivery, such as links, is erased. */
    void markDelivered(UUID eventId, Instant deliveredAt);

    /**
     * Records a failed delivery.
     *
     * @param nextAttemptAt when to try again
     * @param giveUp whether no more attempts will be made
     * @param reason short description of the failure, without personal data
     */
    void markFailed(UUID eventId, int attempts, Instant nextAttemptAt, boolean giveUp, String reason);
}
