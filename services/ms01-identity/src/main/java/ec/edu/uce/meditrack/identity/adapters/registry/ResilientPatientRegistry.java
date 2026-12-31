package ec.edu.uce.meditrack.identity.adapters.registry;

import ec.edu.uce.meditrack.identity.domain.NationalIdTakenException;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.PatientRegistryUnavailableException;
import ec.edu.uce.meditrack.identity.ports.out.PatientRegistryPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.Objects;

/**
 * Protects the creation of profiles in MS-11 with a retry and a circuit breaker. It implements the
 * same port as the REST client, so the registration does not change (open/closed principle).
 *
 * <p><b>Retry:</b> up to 3 tries, 200 ms apart, when MS-11 was not reachable, was too slow or
 * answered 5xx. Creating the same profile twice is safe in MS-11, so a try that timed out after
 * MS-11 saved the profile is answered 200 the second time. A 4xx is never tried again: the same
 * request gets the same answer, and a repeated identity card is the person's mistake.
 *
 * <p><b>Circuit breaker:</b> when half of the last 10 registrations could not reach MS-11, it is not
 * called for 30 seconds and the registration fails at once with 503. A repeated identity card does
 * not count: MS-11 is alive.
 *
 * <p>The removal of a profile (the compensation) bypasses the breaker, so a profile is never left
 * behind because the breaker happened to be open; it is still tried 3 times.
 */
final class ResilientPatientRegistry implements PatientRegistryPort {

    static final String BREAKER_NAME = "patient-registry";
    private static final int TRIES = 3;
    private static final Duration PAUSE_BEFORE_RETRY = Duration.ofMillis(200);

    private final PatientRegistryPort registry;
    private final CircuitBreaker breaker;
    private final Retry retry;

    ResilientPatientRegistry(PatientRegistryPort registry, CircuitBreaker breaker) {
        this.registry = Objects.requireNonNull(registry);
        this.breaker = Objects.requireNonNull(breaker);
        this.retry = Retry.of(BREAKER_NAME, RetryConfig.custom()
                .maxAttempts(TRIES)
                .waitDuration(PAUSE_BEFORE_RETRY)
                .retryOnException(ResilientPatientRegistry::isWorthTryingAgain)
                .build());
    }

    /** Creates (or returns) the breaker of the registry and says which failures count. */
    static CircuitBreaker breaker(CircuitBreakerRegistry registry, CircuitBreakerProperties settings) {
        CircuitBreakerConfig config = settings.toConfig()
                .recordExceptions(PatientRegistryUnavailableException.class)
                .ignoreExceptions(NationalIdTakenException.class, RestPatientRegistry.Refused.class)
                .build();
        return registry.circuitBreaker(BREAKER_NAME, config);
    }

    @Override
    public void createProfile(String patientId, PatientRegistration registration) {
        try {
            // The retry is inside the breaker: a registration that fails 3 times counts once
            breaker.executeRunnable(Retry.decorateRunnable(retry,
                    () -> registry.createProfile(patientId, registration)));
        } catch (CallNotPermittedException e) {
            throw new PatientRegistryUnavailableException("the circuit of MS-11 is open", e);
        }
    }

    @Override
    public void removeProfile(String patientId) {
        Retry.decorateRunnable(retry, () -> registry.removeProfile(patientId)).run();
    }

    private static boolean isWorthTryingAgain(Throwable failure) {
        return failure instanceof PatientRegistryUnavailableException
                && !(failure instanceof RestPatientRegistry.Refused);
    }
}
