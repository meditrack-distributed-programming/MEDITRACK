package ec.edu.uce.meditrack.identity.adapters.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.identity.domain.EventDeliveryException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The circuit breaker in front of n8n, with a fake receiver. */
class ResilientEventPublisherTest {

    // Shortened so the test does not wait 30 s
    private static final Duration WAIT_IN_OPEN = Duration.ofMillis(100);

    private FakeReceiver receiver;
    private CircuitBreaker breaker;
    private ResilientEventPublisher publisher;

    @BeforeEach
    void setUp() {
        receiver = new FakeReceiver();
        CircuitBreakerProperties settings =
                new CircuitBreakerProperties(10, 50, WAIT_IN_OPEN, 3, Duration.ofSeconds(2));
        breaker = ResilientEventPublisher.breaker(CircuitBreakerRegistry.ofDefaults(), settings);
        publisher = new ResilientEventPublisher(receiver, breaker);
    }

    @Test
    void isEnabledWhileTheReceiverAnswers() {
        publishWith(true, 10);

        assertThat(publisher.enabled()).isTrue();
        assertThat(receiver.received).isEqualTo(10);
    }

    @Test
    void reportsItselfDisabledWhileTheBreakerIsOpen() {
        publishWith(false, 10);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
        assertThat(publisher.enabled()).isFalse();
    }

    @Test
    void staysDisabledWhenNoReceiverIsConfigured() {
        receiver.configured = false;

        assertThat(publisher.enabled()).isFalse();
    }

    @Test
    void movesToHalfOpenByItselfAfterTheWait() throws InterruptedException {
        publishWith(false, 10);

        Thread.sleep(WAIT_IN_OPEN.multipliedBy(3).toMillis());

        assertThat(breaker.getState()).isEqualTo(State.HALF_OPEN);
        assertThat(publisher.enabled()).isTrue();
    }

    @Test
    void closesAgainWhenTheTestDeliveriesSucceed() throws InterruptedException {
        publishWith(false, 10);
        Thread.sleep(WAIT_IN_OPEN.multipliedBy(3).toMillis());

        publishWith(true, 3);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    private void publishWith(boolean receiverUp, int times) {
        receiver.up = receiverUp;
        for (int i = 0; i < times; i++) {
            try {
                publisher.publish(event());
            } catch (EventDeliveryException expected) {
                // The test checks the state of the breaker, not each answer
            }
        }
    }

    private static OutboxEvent event() {
        return new OutboxEvent(UUID.randomUUID(), OutboxEvent.PATIENT_REGISTERED, UUID.randomUUID(),
                Map.of("username", "patient.ana"), Instant.now(), 0);
    }

    /** A receiver whose answer the test chooses. */
    private static final class FakeReceiver implements EventPublisherPort {

        private boolean configured = true;
        private boolean up = true;
        private int received;

        @Override
        public boolean enabled() {
            return configured;
        }

        @Override
        public void publish(OutboxEvent event) {
            if (!up) {
                throw new EventDeliveryException("HTTP 503");
            }
            received++;
        }
    }
}
