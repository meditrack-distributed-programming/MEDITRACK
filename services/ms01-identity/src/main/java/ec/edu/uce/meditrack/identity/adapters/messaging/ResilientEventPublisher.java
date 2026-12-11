package ec.edu.uce.meditrack.identity.adapters.messaging;

import ec.edu.uce.meditrack.identity.domain.EventDeliveryException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Objects;

/**
 * Puts a circuit breaker in front of the delivery of events to n8n.
 *
 * <p>While the breaker is open the publisher reports itself as not enabled, so the outbox relay
 * leaves the events waiting without spending their delivery attempts. The breaker moves to
 * half-open by itself after the wait, because no call reaches it while it is open.
 */
final class ResilientEventPublisher implements EventPublisherPort {

    static final String BREAKER_NAME = "n8n-webhook";

    private final EventPublisherPort publisher;
    private final CircuitBreaker breaker;

    ResilientEventPublisher(EventPublisherPort publisher, CircuitBreaker breaker) {
        this.publisher = Objects.requireNonNull(publisher);
        this.breaker = Objects.requireNonNull(breaker);
    }

    /** Creates (or returns) the webhook breaker with the failures that apply to it. */
    static CircuitBreaker breaker(CircuitBreakerRegistry registry, CircuitBreakerProperties settings) {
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
     * Sends the event through the breaker. The relay asks {@link #enabled()} before each event, so
     * a call refused by the breaker does not happen in practice; if it did, it reaches the relay
     * scheduler as an error of the round and the event keeps its attempts.
     */
    @Override
    public void publish(OutboxEvent event) {
        breaker.executeRunnable(() -> publisher.publish(event));
    }
}
