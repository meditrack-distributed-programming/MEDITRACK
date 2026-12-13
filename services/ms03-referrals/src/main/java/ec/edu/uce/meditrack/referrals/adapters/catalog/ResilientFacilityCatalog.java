package ec.edu.uce.meditrack.referrals.adapters.catalog;

import ec.edu.uce.meditrack.referrals.adapters.catalog.CatalogProperties.CircuitBreakerSettings;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.ports.out.CatalogFacility;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * Protects the calls to MS-02 with a retry and a circuit breaker. It implements the same port as the
 * REST adapter, so the use case does not change (open/closed principle).
 *
 * <p><b>Retry:</b> one more try, 200 ms later, but only when MS-02 was not reachable or answered 5xx.
 * Asking for a facility changes nothing, so asking twice is safe. It is never tried again after a
 * timeout (waiting again would only double the delay) or after a 4xx (the same request fails again).
 *
 * <p><b>Circuit breaker:</b> when half of the last 10 questions fail, MS-02 is not called for 30
 * seconds and every question fails at once with {@link FacilityCatalogUnavailableException} (503).
 * A 4xx does not count as a failure: MS-02 is alive and it is the request that was refused.
 */
final class ResilientFacilityCatalog implements FacilityCatalogPort {

    static final String BREAKER_NAME = "facility-catalog";
    private static final Duration PAUSE_BEFORE_RETRY = Duration.ofMillis(200);

    private final FacilityCatalogPort catalog;
    private final CircuitBreaker breaker;
    private final Retry retry;

    ResilientFacilityCatalog(FacilityCatalogPort catalog, CircuitBreaker breaker) {
        this.catalog = Objects.requireNonNull(catalog);
        this.breaker = Objects.requireNonNull(breaker);
        this.retry = Retry.of(BREAKER_NAME, RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(PAUSE_BEFORE_RETRY)
                .retryOnException(ResilientFacilityCatalog::isWorthTryingAgain)
                .build());
    }

    /** Creates (or returns) the breaker of the catalog and says which failures count. */
    static CircuitBreaker breaker(CircuitBreakerRegistry registry, CircuitBreakerSettings settings) {
        CircuitBreakerConfig config = settings.toConfig()
                .recordExceptions(FacilityCatalogUnavailableException.class)
                .ignoreExceptions(RestFacilityCatalog.Refused.class)
                .build();
        return registry.circuitBreaker(BREAKER_NAME, config);
    }

    @Override
    public Optional<CatalogFacility> findById(FacilityId id) {
        try {
            // The retry is inside the breaker: a question that fails twice counts as one failure
            return breaker.executeSupplier(Retry.decorateSupplier(retry, () -> catalog.findById(id)));
        } catch (CallNotPermittedException e) {
            throw new FacilityCatalogUnavailableException("The circuit of the catalog is open", e);
        }
    }

    private static boolean isWorthTryingAgain(Throwable failure) {
        return failure instanceof FacilityCatalogUnavailableException
                && !(failure instanceof RestFacilityCatalog.Refused)
                && !(failure instanceof RestFacilityCatalog.TimedOut);
    }
}
