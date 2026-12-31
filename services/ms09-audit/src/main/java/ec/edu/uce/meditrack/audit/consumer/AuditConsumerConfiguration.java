package ec.edu.uce.meditrack.audit.consumer;

import ec.edu.uce.meditrack.audit.service.AuditTrailService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Builds the consumer of the audited topics. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuditConsumerProperties.class)
class AuditConsumerConfiguration {

    @Bean
    AuditEventConsumer auditEventConsumer(AuditConsumerProperties properties, AuditTrailService trail,
            JsonMapper json) {
        return new AuditEventConsumer(properties, trail, new AuditEventParser(json));
    }
}
