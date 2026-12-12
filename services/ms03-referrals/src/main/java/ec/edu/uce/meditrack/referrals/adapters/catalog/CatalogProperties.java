package ec.edu.uce.meditrack.referrals.adapters.catalog;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the catalog of facilities (MS-02) is, how long MS-03 waits for it and when it stops asking.
 *
 * @param baseUrl address of MS-02: the internal load balancer in AWS, a local address otherwise
 * @param connectTimeout time limit to connect
 * @param readTimeout time limit to receive the answer
 * @param circuitBreaker when to stop calling MS-02 for a while
 */
@ConfigurationProperties("meditrack.catalog")
record CatalogProperties(
        @DefaultValue("http://localhost:8082") URI baseUrl,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout,
        @DefaultValue CircuitBreakerSettings circuitBreaker) {

    /**
     * The values agreed for every circuit breaker of the project.
     *
     * @param windowSize number of recent calls that are evaluated
     * @param failureRate percentage of failed or slow calls that opens the breaker
     * @param waitInOpenState time the breaker refuses every call before it lets a few through
     * @param callsInHalfOpenState test calls after the wait; if they succeed the breaker closes
     * @param slowCall a call that takes longer than this counts as slow
     */
    record CircuitBreakerSettings(
            @DefaultValue("10") int windowSize,
            @DefaultValue("50") float failureRate,
            @DefaultValue("30s") Duration waitInOpenState,
            @DefaultValue("3") int callsInHalfOpenState,
            @DefaultValue("2s") Duration slowCall) {

        CircuitBreakerConfig.Builder toConfig() {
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
}
