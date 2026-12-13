package ec.edu.uce.meditrack.identity.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

/** The health report of the circuit breakers. */
class CircuitBreakersHealthIndicatorTest {

    private final CircuitBreakerRegistry registry = CircuitBreakerRegistry.ofDefaults();
    private final CircuitBreakersHealthIndicator indicator =
            new CircuitBreakersHealthIndicator(registry);

    @Test
    void anOpenBreakerIsUnknownAndNeverDown() {
        registry.circuitBreaker("directory").transitionToOpenState();
        registry.circuitBreaker("n8n-webhook");

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UNKNOWN);
        assertThat(state(health, "directory")).isEqualTo("OPEN");
        assertThat(state(health, "n8n-webhook")).isEqualTo("CLOSED");
    }

    private static Object state(Health health, String breaker) {
        return ((Map<?, ?>) health.getDetails().get(breaker)).get("state");
    }
}
