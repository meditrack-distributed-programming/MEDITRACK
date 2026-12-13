package ec.edu.uce.meditrack.referrals.adapters.messaging;

import ec.edu.uce.meditrack.referrals.ports.out.EventPublisher;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the Kafka publisher and puts the circuit breaker around it. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MessagingProperties.class)
class MessagingConfiguration {

    @Bean(destroyMethod = "close")
    EventPublisher eventPublisher(MessagingProperties properties, CircuitBreakerRegistry registry) {
        return new ResilientEventPublisher(
                new KafkaEventPublisher(properties),
                ResilientEventPublisher.breaker(registry, properties.circuitBreaker()));
    }
}
