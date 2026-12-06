package ec.edu.uce.meditrack.identity.adapters.ldap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryAccount;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The circuit breaker in front of the directory, with a fake directory and the agreed values. */
class ResilientDirectoryPortTest {

    private static final Credentials CREDENTIALS = new Credentials("dr.house", "secret");
    // The agreed values, except the open time, shortened so the test does not wait 30 s
    private static final Duration WAIT_IN_OPEN = Duration.ofMillis(100);

    private FakeDirectory directory;
    private CircuitBreaker breaker;
    private ResilientDirectoryPort port;

    @BeforeEach
    void setUp() {
        directory = new FakeDirectory();
        CircuitBreakerProperties settings =
                new CircuitBreakerProperties(10, 50, WAIT_IN_OPEN, 3, Duration.ofSeconds(2));
        breaker = ResilientDirectoryPort.breaker(CircuitBreakerRegistry.ofDefaults(), settings);
        port = new ResilientDirectoryPort(directory, breaker);
    }

    @Test
    void passesTheAccountThroughWhileTheDirectoryAnswers() {
        DirectoryAccount account = port.authenticate(CREDENTIALS);

        assertThat(account.username()).isEqualTo("dr.house");
        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void opensWhenHalfOfTheLastTenCallsFindTheDirectoryDown() {
        callWith(Outcome.SUCCESS, 5);
        callWith(Outcome.UNAVAILABLE, 5);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    @Test
    void staysClosedBelowTheFailureRate() {
        callWith(Outcome.SUCCESS, 6);
        callWith(Outcome.UNAVAILABLE, 4);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void wrongPasswordsNeverOpenTheBreaker() {
        callWith(Outcome.WRONG_PASSWORD, 20);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void whileOpenItFailsAtOnceWithoutCallingTheDirectory() {
        callWith(Outcome.UNAVAILABLE, 10);
        int callsBefore = directory.calls;

        assertThatThrownBy(() -> port.authenticate(CREDENTIALS))
                .isInstanceOf(DirectoryUnavailableException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(directory.calls).isEqualTo(callsBefore);
    }

    @Test
    void closesAgainWhenTheTestCallsSucceedAfterTheWait() throws InterruptedException {
        callWith(Outcome.UNAVAILABLE, 10);
        Thread.sleep(WAIT_IN_OPEN.multipliedBy(2).toMillis());

        callWith(Outcome.SUCCESS, 1);
        assertThat(breaker.getState()).isEqualTo(State.HALF_OPEN);
        callWith(Outcome.SUCCESS, 2);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void opensAgainWhenTheTestCallsFail() throws InterruptedException {
        callWith(Outcome.UNAVAILABLE, 10);
        Thread.sleep(WAIT_IN_OPEN.multipliedBy(2).toMillis());

        callWith(Outcome.UNAVAILABLE, 3);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    /** Signs in {@code times} times with the directory answering as {@code outcome}. */
    private void callWith(Outcome outcome, int times) {
        directory.outcome = outcome;
        for (int i = 0; i < times; i++) {
            try {
                port.authenticate(CREDENTIALS);
            } catch (InvalidCredentialsException | DirectoryUnavailableException expected) {
                // The test checks the state of the breaker, not each answer
            }
        }
    }

    private enum Outcome { SUCCESS, WRONG_PASSWORD, UNAVAILABLE }

    /** A directory whose answer the test chooses. */
    private static final class FakeDirectory implements DirectoryPort {

        private Outcome outcome = Outcome.SUCCESS;
        private int calls;

        @Override
        public DirectoryAccount authenticate(Credentials credentials) {
            calls++;
            return switch (outcome) {
                case SUCCESS -> new DirectoryAccount(UUID.randomUUID(), credentials.username());
                case WRONG_PASSWORD -> throw new InvalidCredentialsException();
                case UNAVAILABLE -> throw new DirectoryUnavailableException(
                        new IllegalStateException("connection refused"));
            };
        }
    }
}
