package ec.edu.uce.meditrack.notifications.config;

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
 * <p>A breaker that is not closed is reported as UNKNOWN, never as DOWN, so the main health
 * endpoint read by the load balancer and the Docker health check stays UP and HTTP 200. An open
 * breaker of the Keycloak keys must not take MS-06 out of rotation, since tokens signed with the
 * cached keys still work. The table itself is checked by {@code NoticeTableHealthIndicator}.
 *
 * <p>MS-01 has its own copy of this class on purpose: the microservices share no library.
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
