package ec.edu.uce.meditrack.referrals.adapters.catalog;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * Shows the state of every circuit breaker (closed, open or half-open) at
 * {@code /actuator/health/resilience}.
 *
 * <p>An open breaker is reported as UNKNOWN, never as DOWN. The load balancer reads the main health:
 * if MS-02 being down made this service DOWN, the balancer would take out of rotation a service
 * that can still answer everything that does not need MS-02.
 */
final class CircuitBreakersHealthIndicator implements HealthIndicator {

    private final CircuitBreakerRegistry registry;

    CircuitBreakersHealthIndicator(CircuitBreakerRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Health health() {
        Map<String, Object> breakers = new TreeMap<>();
        boolean allClosed = true;
        for (CircuitBreaker breaker : registry.getAllCircuitBreakers()) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("state", breaker.getState().name());
            // -1 until the window holds enough calls to compute it
            details.put("failureRate", breaker.getMetrics().getFailureRate());
            breakers.put(breaker.getName(), details);
            allClosed &= breaker.getState() == CircuitBreaker.State.CLOSED;
        }
        Health.Builder status = allClosed ? Health.up() : Health.unknown();
        return status.withDetails(breakers).build();
    }
}
