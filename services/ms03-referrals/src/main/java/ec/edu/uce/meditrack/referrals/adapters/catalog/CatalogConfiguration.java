package ec.edu.uce.meditrack.referrals.adapters.catalog;

import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the adapter of the facility catalog and puts the retry and the circuit breaker around it. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CatalogProperties.class)
class CatalogConfiguration {

    @Bean
    CircuitBreakerRegistry circuitBreakerRegistry() {
        return CircuitBreakerRegistry.ofDefaults();
    }

    /** Read at /actuator/health/resilience (the name of the contributor is "circuitBreakers"). */
    @Bean
    CircuitBreakersHealthIndicator circuitBreakersHealthIndicator(CircuitBreakerRegistry registry) {
        return new CircuitBreakersHealthIndicator(registry);
    }

    @Bean
    FacilityCatalogPort facilityCatalog(CatalogProperties properties, CircuitBreakerRegistry registry) {
        return new ResilientFacilityCatalog(
                new RestFacilityCatalog(properties),
                ResilientFacilityCatalog.breaker(registry, properties.circuitBreaker()));
    }
}
