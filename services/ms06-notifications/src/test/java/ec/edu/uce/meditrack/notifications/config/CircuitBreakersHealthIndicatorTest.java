package ec.edu.uce.meditrack.notifications.config;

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
    void isUpWhenEveryBreakerIsClosed() {
        registry.circuitBreaker("notice-store");
        registry.circuitBreaker("ms01-keys");

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsOnlyKeys("ms01-keys", "notice-store");
        assertThat(state(health, "notice-store")).isEqualTo("CLOSED");
    }

    @Test
    void anOpenBreakerIsUnknownAndNeverDown() {
        registry.circuitBreaker("notice-store").transitionToOpenState();
        registry.circuitBreaker("ms01-keys");

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UNKNOWN);
        assertThat(state(health, "notice-store")).isEqualTo("OPEN");
        assertThat(state(health, "ms01-keys")).isEqualTo("CLOSED");
    }

    @Test
    void aHalfOpenBreakerIsAlsoReported() {
        registry.circuitBreaker("notice-store").transitionToOpenState();
        registry.circuitBreaker("notice-store").transitionToHalfOpenState();

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UNKNOWN);
        assertThat(state(health, "notice-store")).isEqualTo("HALF_OPEN");
    }

    @Test
    void showsTheNumbersOfTheWindow() {
        registry.circuitBreaker("notice-store");

        Map<?, ?> store = (Map<?, ?>) indicator.health().getDetails().get("notice-store");

        assertThat(store.keySet().stream().map(Object::toString))
                .containsExactly("state", "failureRate", "bufferedCalls", "failedCalls");
    }

    private static Object state(Health health, String breaker) {
        return ((Map<?, ?>) health.getDetails().get(breaker)).get("state");
    }
}
