package ec.edu.uce.meditrack.identity.adapters.ldap;

import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryAccount;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Objects;

/**
 * Puts a circuit breaker in front of the directory. It implements the same port, so the sign-in use
 * case does not change (open/closed principle).
 *
 * <p>Only an unreachable or slow directory counts as a failure. A refused sign-in is ignored:
 * otherwise someone trying passwords could open the breaker and block the sign-in of everybody.
 * While the breaker is open the directory is not called and the sign-in fails at once with
 * {@link DirectoryUnavailableException} (HTTP 503).
 */
final class ResilientDirectoryPort implements DirectoryPort {

    static final String BREAKER_NAME = "directory";

    private final DirectoryPort directory;
    private final CircuitBreaker breaker;

    ResilientDirectoryPort(DirectoryPort directory, CircuitBreaker breaker) {
        this.directory = Objects.requireNonNull(directory);
        this.breaker = Objects.requireNonNull(breaker);
    }

    /** Creates (or returns) the directory breaker with the failures that apply to it. */
    static CircuitBreaker breaker(CircuitBreakerRegistry registry, CircuitBreakerProperties settings) {
        CircuitBreakerConfig config = settings.toConfig()
                .recordExceptions(DirectoryUnavailableException.class)
                .ignoreExceptions(InvalidCredentialsException.class)
                .build();
        return registry.circuitBreaker(BREAKER_NAME, config);
    }

    @Override
    public DirectoryAccount authenticate(Credentials credentials) {
        try {
            return breaker.executeSupplier(() -> directory.authenticate(credentials));
        } catch (CallNotPermittedException e) {
            throw new DirectoryUnavailableException(e);
        }
    }
}
