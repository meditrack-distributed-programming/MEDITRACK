package ec.edu.uce.meditrack.identity.adapters.bootstrap;

import ec.edu.uce.meditrack.identity.ports.in.RegisterServiceClientUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the automation client when the service starts, if its secret is configured. Only a hash
 * of the secret reaches the database.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ServiceClientProperties.class)
class ServiceClientRegistration {

    private static final Logger log = LoggerFactory.getLogger(ServiceClientRegistration.class);

    @Bean
    ApplicationRunner registerAutomationClient(
            RegisterServiceClientUseCase register, ServiceClientProperties properties) {
        return arguments -> {
            if (properties.secret() == null || properties.secret().isBlank()) {
                log.info("No secret configured for the automation client");
                return;
            }
            boolean changed = register.register(
                    properties.clientId(), properties.secret(), properties.scopes());
            log.atInfo()
                    .addKeyValue("event", "service_client_registration")
                    .addKeyValue("client_id", properties.clientId())
                    .addKeyValue("changed", changed)
                    .log("Automation client registered");
        };
    }
}
