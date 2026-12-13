package ec.edu.uce.meditrack.referrals.adapters.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.ports.out.EventDeliveryException;
import ec.edu.uce.meditrack.referrals.ports.out.EventPublisher;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The circuit breaker in front of Kafka, with a publisher that fails on demand. */
class ResilientEventPublisherTest {

    private static final PendingEvent EVENT =
            new PendingEvent(UUID.randomUUID(), UUID.randomUUID(), "ReferralSubmitted", "{}", 0);

    @Test
    void afterTooManyFailuresTheBreakerOpensAndThePublisherReportsItselfNotEnabled() {
        FailingPublisher kafka = new FailingPublisher();
        CircuitBreaker breaker = ResilientEventPublisher.breaker(CircuitBreakerRegistry.ofDefaults(),
                new CircuitBreakerSettings(4, 50, Duration.ofMinutes(1), 1, Duration.ofSeconds(2)));
        ResilientEventPublisher publisher = new ResilientEventPublisher(kafka, breaker);
        assertThat(publisher.enabled()).isTrue();

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> publisher.publish(EVENT)).isInstanceOf(EventDeliveryException.class);
        }

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
        // The relay asks first, so the events wait without spending their attempts
        assertThat(publisher.enabled()).isFalse();
        assertThat(kafka.calls).isEqualTo(4);
    }

    private static final class FailingPublisher implements EventPublisher {
        int calls;

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public void publish(PendingEvent event) {
            calls++;
            throw new EventDeliveryException("Kafka did not confirm the event", null);
        }
    }
}
