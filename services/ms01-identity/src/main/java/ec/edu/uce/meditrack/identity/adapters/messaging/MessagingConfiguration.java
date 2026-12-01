package ec.edu.uce.meditrack.identity.adapters.messaging;

import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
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

    @Bean
    EventPublisherPort eventPublisherPort(WebhookProperties properties) {
        // Spring Boot 4 offers no shared builder without the REST client starter; a plain one is enough
        return new WebhookEventPublisher(RestClient.builder(), properties);
    }

    @Bean
    OutboxRelayScheduler outboxRelayScheduler(RelayOutboxUseCase relay) {
        return new OutboxRelayScheduler(relay);
    }
}
