package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.query.ReadModelUnavailableException;
import ec.edu.uce.meditrack.referrals.query.ReferralDetailView;
import ec.edu.uce.meditrack.referrals.query.ReferralPage;
import ec.edu.uce.meditrack.referrals.query.ReferralReadStore;
import ec.edu.uce.meditrack.referrals.query.ReferralSearch;
import ec.edu.uce.meditrack.referrals.query.Viewer;
import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Puts a circuit breaker in front of the reads. When half of the last 10 reads fail or are slow,
 * OpenSearch is not asked for 30 seconds and every read answers 503 at once, so a slow search engine
 * cannot pile up requests and hold the threads of the service. The commands do not use it.
 */
final class ResilientReferralReadStore implements ReferralReadStore {

    static final String BREAKER_NAME = "opensearch";

    private final ReferralReadStore store;
    private final CircuitBreaker breaker;

    ResilientReferralReadStore(ReferralReadStore store, CircuitBreaker breaker) {
        this.store = Objects.requireNonNull(store);
        this.breaker = Objects.requireNonNull(breaker);
    }

    static CircuitBreaker breaker(CircuitBreakerRegistry registry, CircuitBreakerSettings settings) {
        return registry.circuitBreaker(BREAKER_NAME,
                settings.toConfig().recordExceptions(ReadModelUnavailableException.class).build());
    }

    @Override
    public ReferralPage search(Viewer viewer, ReferralSearch search) {
        return guarded(() -> store.search(viewer, search));
    }

    @Override
    public Optional<ReferralDetailView> findById(Viewer viewer, UUID id) {
        return guarded(() -> store.findById(viewer, id));
    }

    private <T> T guarded(Supplier<T> read) {
        try {
            return breaker.executeSupplier(read);
        } catch (CallNotPermittedException e) {
            throw new ReadModelUnavailableException("The circuit of the read model is open", e);
        }
    }
}
