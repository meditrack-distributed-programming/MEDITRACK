package ec.edu.uce.meditrack.referrals.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import java.time.Duration;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The values agreed for every circuit breaker of the project.
 *
 * @param windowSize number of recent calls that are evaluated
 * @param failureRate percentage of failed or slow calls that opens the breaker
 * @param waitInOpenState time the breaker refuses every call before it lets a few through
 * @param callsInHalfOpenState test calls after the wait; if they succeed the breaker closes
 * @param slowCall a call that takes longer than this counts as slow
 */
public record CircuitBreakerSettings(
        @DefaultValue("10") int windowSize,
        @DefaultValue("50") float failureRate,
        @DefaultValue("30s") Duration waitInOpenState,
        @DefaultValue("3") int callsInHalfOpenState,
        @DefaultValue("2s") Duration slowCall) {

    public CircuitBreakerConfig.Builder toConfig() {
        return CircuitBreakerConfig.custom()
                .slidingWindowType(SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(windowSize)
                // The library would wait for 100 calls by default
                .minimumNumberOfCalls(windowSize)
                .failureRateThreshold(failureRate)
                .slowCallRateThreshold(failureRate)
                .slowCallDurationThreshold(slowCall)
                .waitDurationInOpenState(waitInOpenState)
                .permittedNumberOfCallsInHalfOpenState(callsInHalfOpenState);
    }
}
