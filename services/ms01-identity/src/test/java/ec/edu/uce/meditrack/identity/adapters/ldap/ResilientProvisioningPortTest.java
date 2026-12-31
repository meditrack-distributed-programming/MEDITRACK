package ec.edu.uce.meditrack.identity.adapters.ldap;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.TestRegistrations;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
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
    void opensWhenHalfOfTheLastTenCreationsFindTheDirectoryDown() {
        createWith(Outcome.SUCCESS, 5);
        createWith(Outcome.UNAVAILABLE, 5);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    @Test
    void undoingARegistrationIsNeverBlockedByTheBreaker() {
        createWith(Outcome.UNAVAILABLE, 10);

        port.deletePatient("patient.ana", "PAT-1");

        assertThat(directory.deleted).containsExactly("patient.ana");
    }

    private void createWith(Outcome outcome, int times) {
        directory.outcome = outcome;
        for (int i = 0; i < times; i++) {
            try {
                port.createPatient(TestRegistrations.of(
                        "patient." + i, "Secret-123", "patient" + i + "@example.com"), "PAT-" + i);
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
        public UUID createPatient(PatientRegistration registration, String patientId) {
            calls++;
            return switch (outcome) {
                case SUCCESS -> {
                    created.add(registration.username() + " " + patientId);
                    yield UUID.randomUUID();
                }
                case NAME_TAKEN -> throw new UsernameTakenException();
                case WEAK_PASSWORD -> throw new WeakPasswordException();
                case UNAVAILABLE -> throw new DirectoryUnavailableException(
                        new IllegalStateException("connection refused"));
            };
        }

        @Override
        public void enablePatient(String username) {
            // Not used by these tests
        }

        @Override
        public void deletePatient(String username, String patientId) {
            deleted.add(username);
        }
    }
}
