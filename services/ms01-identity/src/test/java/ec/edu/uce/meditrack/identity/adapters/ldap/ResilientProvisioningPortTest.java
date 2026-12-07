package ec.edu.uce.meditrack.identity.adapters.ldap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The circuit breaker in front of the creation of patient accounts, with a fake directory. */
class ResilientProvisioningPortTest {

    private FakeDirectory directory;
    private CircuitBreaker breaker;
    private ResilientProvisioningPort port;

    @BeforeEach
    void setUp() {
        directory = new FakeDirectory();
        CircuitBreakerProperties settings = new CircuitBreakerProperties(
                10, 50, Duration.ofSeconds(30), 3, Duration.ofSeconds(2));
        breaker = ResilientProvisioningPort.breaker(CircuitBreakerRegistry.ofDefaults(), settings);
        port = new ResilientProvisioningPort(directory, breaker);
    }

    @Test
    void passesTheNameOfThePersonToTheDirectory() {
        port.createPatient("patient.ana", "Secret-123", "Ana", "Lopez");

        assertThat(directory.created).containsExactly("patient.ana Ana Lopez");
    }

    @Test
    void opensWhenHalfOfTheLastTenCreationsFindTheDirectoryDown() {
        createWith(Outcome.SUCCESS, 5);
        createWith(Outcome.UNAVAILABLE, 5);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    @Test
    void mistakesOfThePersonNeverOpenTheBreaker() {
        createWith(Outcome.NAME_TAKEN, 10);
        createWith(Outcome.WEAK_PASSWORD, 10);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void whileOpenItFailsAtOnceWithoutCallingTheDirectory() {
        createWith(Outcome.UNAVAILABLE, 10);
        int callsBefore = directory.calls;

        assertThatThrownBy(() -> port.createPatient("patient.ana", "Secret-123"))
                .isInstanceOf(DirectoryUnavailableException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(directory.calls).isEqualTo(callsBefore);
    }

    @Test
    void undoingARegistrationIsNeverBlockedByTheBreaker() {
        createWith(Outcome.UNAVAILABLE, 10);

        port.deletePatient("patient.ana");

        assertThat(directory.deleted).containsExactly("patient.ana");
    }

    private void createWith(Outcome outcome, int times) {
        directory.outcome = outcome;
        for (int i = 0; i < times; i++) {
            try {
                port.createPatient("patient." + i, "Secret-123");
            } catch (DirectoryUnavailableException | UsernameTakenException
                    | WeakPasswordException expected) {
                // The test checks the state of the breaker, not each answer
            }
        }
    }

    private enum Outcome { SUCCESS, NAME_TAKEN, WEAK_PASSWORD, UNAVAILABLE }

    /** A directory whose answer the test chooses. */
    private static final class FakeDirectory implements DirectoryProvisioningPort {

        private Outcome outcome = Outcome.SUCCESS;
        private int calls;
        private final List<String> created = new ArrayList<>();
        private final List<String> deleted = new ArrayList<>();

        @Override
        public UUID createPatient(String username, String password) {
            return createPatient(username, password, "", "");
        }

        @Override
        public UUID createPatient(String username, String password, String givenName,
                String surname) {
            calls++;
            return switch (outcome) {
                case SUCCESS -> {
                    created.add(username + " " + givenName + " " + surname);
                    yield UUID.randomUUID();
                }
                case NAME_TAKEN -> throw new UsernameTakenException();
                case WEAK_PASSWORD -> throw new WeakPasswordException();
                case UNAVAILABLE -> throw new DirectoryUnavailableException(
                        new IllegalStateException("connection refused"));
            };
        }

        @Override
        public void deletePatient(String username) {
            deleted.add(username);
        }
    }
}
