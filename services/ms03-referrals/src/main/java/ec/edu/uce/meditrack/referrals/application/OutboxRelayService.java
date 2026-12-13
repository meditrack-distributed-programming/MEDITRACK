package ec.edu.uce.meditrack.referrals.application;

import ec.edu.uce.meditrack.referrals.ports.in.RelayOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.EventDeliveryException;
import ec.edu.uce.meditrack.referrals.ports.out.EventPublisher;
import ec.edu.uce.meditrack.referrals.ports.out.OutboxRelayStore;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Publishes the events of the outbox (Transactional Outbox relay). A failed publication is retried
 * with an exponential backoff: 5 s, 10 s, 20 s ... up to 15 minutes between attempts, and the event
 * is given up after {@value #MAX_ATTEMPTS} attempts. Delivery is at least once: a consumer drops a
 * repeated event with its event_id.
 */
public class OutboxRelayService implements RelayOutbox {

    static final int MAX_ATTEMPTS = 10;
    private static final int BATCH = 20;
    private static final Duration FIRST_DELAY = Duration.ofSeconds(5);
    private static final Duration MAX_DELAY = Duration.ofMinutes(15);

    private final OutboxRelayStore store;
    private final EventPublisher publisher;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    public OutboxRelayService(
            OutboxRelayStore store, EventPublisher publisher, UnitOfWork unitOfWork, Clock clock) {
        this.store = store;
        this.publisher = publisher;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    @Override
    public int relayDue() {
        if (!publisher.enabled()) {
            return 0;
        }
        return unitOfWork.run(this::round);
    }

    private int round() {
        if (!store.claimRound()) {
            // Another running task is relaying; this one waits for the next round
            return 0;
        }
        int published = 0;
        for (PendingEvent event : store.findDue(clock.instant(), BATCH)) {
            if (!publisher.enabled()) {
                // The broker went down during this round: the rest wait and keep their attempts
                break;
            }
            try {
                publisher.publish(event);
                store.markPublished(event.id(), clock.instant());
                published++;
            } catch (EventDeliveryException failure) {
                int attempts = event.attempts() + 1;
                Instant now = clock.instant();
                store.markFailed(event.id(), attempts, now.plus(delayAfter(attempts)),
                        attempts >= MAX_ATTEMPTS, failure.getMessage());
            }
        }
        return published;
    }

    /** 5 s after the first failure, doubling each time, never more than 15 minutes. */
    static Duration delayAfter(int attempts) {
        Duration delay = FIRST_DELAY.multipliedBy(1L << Math.min(attempts - 1, 20));
        return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
    }
}
