package ec.edu.uce.meditrack.identity.adapters.registry;

import ec.edu.uce.meditrack.identity.ports.out.PatientRegistryPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Builds the client of the patient registry (MS-11) behind its retry and circuit breaker. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PatientRegistryProperties.class)
class PatientRegistryConfiguration {

    @Bean
    PatientRegistryPort patientRegistryPort(PatientRegistryProperties properties,
            CircuitBreakerRegistry breakers, CircuitBreakerProperties breakerSettings) {
        return new ResilientPatientRegistry(
                new RestPatientRegistry(RestClient.builder(), properties),
                ResilientPatientRegistry.breaker(breakers, breakerSettings));
    }
}
