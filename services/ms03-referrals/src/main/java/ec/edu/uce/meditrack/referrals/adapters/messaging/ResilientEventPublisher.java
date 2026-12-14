package ec.edu.uce.meditrack.referrals.adapters.messaging;

import ec.edu.uce.meditrack.referrals.ports.out.EventDeliveryException;
import ec.edu.uce.meditrack.referrals.ports.out.EventPublisher;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Objects;

/**
 * Puts a circuit breaker in front of Kafka.
 *
 * <p>While the breaker is open the publisher reports itself as not enabled, so the relay leaves the
 * events waiting without spending their attempts. The breaker moves to half-open by itself after the
 * wait, because no call reaches it while it is open.
 */
final class ResilientEventPublisher implements EventPublisher, AutoCloseable {

    static final String BREAKER_NAME = "kafka";

    private final EventPublisher publisher;
    private final CircuitBreaker breaker;

    ResilientEventPublisher(EventPublisher publisher, CircuitBreaker breaker) {
        this.publisher = Objects.requireNonNull(publisher);
        this.breaker = Objects.requireNonNull(breaker);
    }

    /** Creates (or returns) the Kafka breaker; only a failed delivery counts against it. */
    static CircuitBreaker breaker(CircuitBreakerRegistry registry, CircuitBreakerSettings settings) {
        CircuitBreakerConfig config = settings.toConfig()
                .recordExceptions(EventDeliveryException.class)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .build();
        return registry.circuitBreaker(BREAKER_NAME, config);
    }

    @Override
    public boolean enabled() {
        return publisher.enabled() && breaker.getState() != State.OPEN;
    }

    /**
     * Sends the event through the breaker. The relay asks {@link #enabled()} before each event, so a
     * call refused by the breaker does not happen in practice.
     */
    @Override
    public void publish(PendingEvent event) {
        breaker.executeRunnable(() -> publisher.publish(event));
    }

    @Override
    public void close() throws Exception {
        if (publisher instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }
}
