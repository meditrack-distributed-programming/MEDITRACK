package ec.edu.uce.meditrack.identity.adapters.ldap;

import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Puts a circuit breaker in front of the creation of patient accounts, so a directory that is down
 * makes the registration fail at once instead of waiting for every timeout.
 *
 * <p>Only an unreachable or slow directory counts as a failure; a name in use or a weak password is
 * a mistake of the person and is ignored. There is no retry here: creating an account is not
 * idempotent. The removal that undoes a failed registration bypasses the breaker, so an account is
 * never left behind because the breaker happened to be open.
 */
final class ResilientProvisioningPort implements DirectoryProvisioningPort {

    static final String BREAKER_NAME = "directory-provisioning";

    private final DirectoryProvisioningPort directory;
    private final CircuitBreaker breaker;

    ResilientProvisioningPort(DirectoryProvisioningPort directory, CircuitBreaker breaker) {
        this.directory = Objects.requireNonNull(directory);
        this.breaker = Objects.requireNonNull(breaker);
    }

    /** Creates (or returns) the provisioning breaker with the failures that apply to it. */
    static CircuitBreaker breaker(CircuitBreakerRegistry registry, CircuitBreakerProperties settings) {
        CircuitBreakerConfig config = settings.toConfig()
                .recordExceptions(DirectoryUnavailableException.class)
                .ignoreExceptions(UsernameTakenException.class, WeakPasswordException.class)
                .build();
        return registry.circuitBreaker(BREAKER_NAME, config);
    }

    @Override
    public UUID createPatient(PatientRegistration registration, String patientId) {
        return guarded(() -> directory.createPatient(registration, patientId));
    }

    @Override
    public void enablePatient(String username) {
        guarded(() -> {
            directory.enablePatient(username);
            return null;
        });
    }

    @Override
    public void deletePatient(String username, String patientId) {
        directory.deletePatient(username, patientId);
    }

    private <T> T guarded(Supplier<T> call) {
        try {
            return breaker.executeSupplier(call);
        } catch (CallNotPermittedException e) {
            throw new DirectoryUnavailableException(e);
        }
    }
}
