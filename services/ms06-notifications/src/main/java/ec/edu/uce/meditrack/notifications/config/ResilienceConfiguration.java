package ec.edu.uce.meditrack.notifications.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** One registry holds every circuit breaker of the service, so their state is read in one place. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CircuitBreakerProperties.class)
class ResilienceConfiguration {

    @Bean
    CircuitBreakerRegistry circuitBreakerRegistry() {
        return CircuitBreakerRegistry.ofDefaults();
    }

    /** Shown at /actuator/health/resilience (contributor name "circuitBreakers"). */
    @Bean
    CircuitBreakersHealthIndicator circuitBreakersHealthIndicator(CircuitBreakerRegistry registry) {
        return new CircuitBreakersHealthIndicator(registry);
    }
}
