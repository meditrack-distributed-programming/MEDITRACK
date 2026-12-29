package ec.edu.uce.meditrack.identity.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * Reports the state of every circuit breaker of the service (closed, open or half-open) and its
 * failure rate.
 *
 * <p>A breaker that is not closed is reported as UNKNOWN, never as DOWN. The load balancer and the
 * Docker health check read the main health endpoint: if an open breaker made the service DOWN, a
 * directory that is down would take the whole service out of rotation, including the parts that
 * still work (the verification links and the outbox). UNKNOWN keeps the main status UP and HTTP 200.
 */
final class CircuitBreakersHealthIndicator implements HealthIndicator {

    private final CircuitBreakerRegistry registry;

    CircuitBreakersHealthIndicator(CircuitBreakerRegistry registry) {
        this.registry = Objects.requireNonNull(registry);
    }

    @Override
    public Health health() {
        Map<String, Object> breakers = new TreeMap<>();
        boolean allClosed = true;
        for (CircuitBreaker breaker : registry.getAllCircuitBreakers()) {
            breakers.put(breaker.getName(), describe(breaker));
            allClosed &= breaker.getState() == CircuitBreaker.State.CLOSED;
        }
        Health.Builder status = allClosed ? Health.up() : Health.unknown();
        return status.withDetails(breakers).build();
    }

    private static Map<String, Object> describe(CircuitBreaker breaker) {
        CircuitBreaker.Metrics metrics = breaker.getMetrics();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("state", breaker.getState().name());
        // -1 until the window holds enough calls to compute it
        details.put("failureRate", metrics.getFailureRate());
        details.put("bufferedCalls", metrics.getNumberOfBufferedCalls());
        details.put("failedCalls", metrics.getNumberOfFailedCalls());
        return details;
    }
}
