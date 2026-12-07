package ec.edu.uce.meditrack.identity.adapters.messaging;

import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

/** Builds the webhook publisher and schedules the outbox relay. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(WebhookProperties.class)
class MessagingConfiguration {

    /** The relay reaches n8n through its circuit breaker. */
    @Bean
    EventPublisherPort eventPublisherPort(WebhookProperties properties,
            CircuitBreakerRegistry breakers, CircuitBreakerProperties breakerSettings) {
        // Spring Boot 4 offers no shared builder without the REST client starter; a plain one is enough
        return new ResilientEventPublisher(
                new WebhookEventPublisher(RestClient.builder(), properties),
                ResilientEventPublisher.breaker(breakers, breakerSettings));
    }

    @Bean
    OutboxRelayScheduler outboxRelayScheduler(RelayOutboxUseCase relay) {
        return new OutboxRelayScheduler(relay);
    }
}
