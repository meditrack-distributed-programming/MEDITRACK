package ec.edu.uce.meditrack.tracking.ports.out;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The alerts raised and whether they were sent: a small outbox. The store keeps at most one alert per
 * referral, version and stage, so two replicas that check at the same time raise it once.
 */
public interface DeadlineAlerts {

    /**
     * Records the alert.
     *
     * @return true if it was recorded now, false if that referral, version and stage already had one
     */
    boolean add(DeadlineAlert alert);

    /**
     * Books the alerts that are not sent yet for the given time, so another replica does not send
     * them at the same time. An alert whose booking ended without being sent can be booked again.
     */
    List<DeadlineAlert> claimPending(Instant now, Duration lease, int limit);

    void markPublished(UUID eventId, Instant publishedAt);
}
