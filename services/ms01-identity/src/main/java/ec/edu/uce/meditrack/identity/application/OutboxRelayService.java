package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.EventDeliveryException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import ec.edu.uce.meditrack.identity.ports.out.OutboxPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Delivers the events of the outbox (Transactional Outbox relay). A failed delivery is retried with
 * an exponential backoff: 5 s, 10 s, 20 s ... up to 15 minutes between attempts, and the event is
 * given up after {@value #MAX_ATTEMPTS} attempts. Delivery is at least once: the receiver drops
 * repetitions with the event identifier.
 */
public class OutboxRelayService implements RelayOutboxUseCase {

    static final int MAX_ATTEMPTS = 10;
    private static final int BATCH = 20;
    private static final Duration FIRST_DELAY = Duration.ofSeconds(5);
    private static final Duration MAX_DELAY = Duration.ofMinutes(15);

    private final OutboxPort outbox;
    private final EventPublisherPort publisher;
    private final Clock clock;

    public OutboxRelayService(OutboxPort outbox, EventPublisherPort publisher, Clock clock) {
        this.outbox = outbox;
        this.publisher = publisher;
        this.clock = clock;
    }

    @Override
    public int relayDue() {
        if (!publisher.enabled()) {
            return 0;
        }
        int delivered = 0;
        for (OutboxEvent event : outbox.findDue(clock.instant(), BATCH)) {
            if (!publisher.enabled()) {
                // The receiver went down during this round: the rest wait and keep their attempts
                break;
            }
            try {
                publisher.publish(event);
                outbox.markDelivered(event.id(), clock.instant());
                delivered++;
            } catch (EventDeliveryException failure) {
                int attempts = event.attempts() + 1;
                Instant now = clock.instant();
                outbox.markFailed(event.id(), attempts, now.plus(delayAfter(attempts)),
                        attempts >= MAX_ATTEMPTS, failure.getMessage());
            }
        }
        return delivered;
    }

    /** 5 s after the first failure, doubling each time, never more than 15 minutes. */
    static Duration delayAfter(int attempts) {
        Duration delay = FIRST_DELAY.multipliedBy(1L << Math.min(attempts - 1, 20));
        return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
    }
}
