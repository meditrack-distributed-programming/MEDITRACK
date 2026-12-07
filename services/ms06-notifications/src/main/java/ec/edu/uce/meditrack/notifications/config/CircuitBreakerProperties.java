package ec.edu.uce.meditrack.notifications.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Values shared by every circuit breaker of the service, the same as in MS-01. Each protected call
 * adds which of its exceptions count as failures.
 *
 * <p>MS-01 has its own copy of this record on purpose: the microservices share no library.
 *
 * @param slidingWindowSize number of recent calls that are evaluated; the breaker never opens before
 *     this many calls were made
 * @param failureRateThreshold percentage of failed (or slow) calls that opens the breaker
 * @param waitInOpenState time the breaker stays open, refusing every call, before it lets a few
 *     calls through to test the dependency
 * @param callsInHalfOpenState test calls allowed after the wait; if enough of them succeed the
 *     breaker closes, otherwise it opens again
 * @param slowCallThreshold a call that takes longer than this counts as slow
 */
@ConfigurationProperties("meditrack.resilience.circuit-breaker")
record CircuitBreakerProperties(
        @DefaultValue("10") int slidingWindowSize,
        @DefaultValue("50") float failureRateThreshold,
        @DefaultValue("30s") Duration waitInOpenState,
        @DefaultValue("3") int callsInHalfOpenState,
        @DefaultValue("2s") Duration slowCallThreshold) {

    CircuitBreakerProperties {
        if (slidingWindowSize < 1 || callsInHalfOpenState < 1) {
            throw new IllegalArgumentException(
                    "meditrack.resilience.circuit-breaker: window and half-open calls must be positive");
        }
        if (failureRateThreshold <= 0 || failureRateThreshold > 100) {
            throw new IllegalArgumentException(
                    "meditrack.resilience.circuit-breaker.failure-rate-threshold must be in (0, 100]");
        }
    }

    /**
     * Starts a configuration with these values. The caller adds the exceptions that count as
     * failures and builds it.
     */
    CircuitBreakerConfig.Builder toConfig() {
        return CircuitBreakerConfig.custom()
                .slidingWindowType(SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(slidingWindowSize)
                // The library would wait for 100 calls by default
                .minimumNumberOfCalls(slidingWindowSize)
                .failureRateThreshold(failureRateThreshold)
                .slowCallRateThreshold(failureRateThreshold)
                .slowCallDurationThreshold(slowCallThreshold)
                .waitDurationInOpenState(waitInOpenState)
                .permittedNumberOfCallsInHalfOpenState(callsInHalfOpenState);
    }
}
