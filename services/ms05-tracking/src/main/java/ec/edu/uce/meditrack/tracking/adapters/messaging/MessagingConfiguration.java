package ec.edu.uce.meditrack.tracking.adapters.messaging;

import ec.edu.uce.meditrack.tracking.ports.in.TrackReferral;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Builds the consumer of the referral events and the publisher of the alerts. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MessagingProperties.class)
class MessagingConfiguration {

    @Bean
    ReferralEventConsumer referralEventConsumer(MessagingProperties properties, TrackReferral trackReferral,
            JsonMapper json) {
        return new ReferralEventConsumer(properties, trackReferral, new ReferralEventParser(json));
    }

    @Bean
    KafkaAlertPublisher kafkaAlertPublisher(MessagingProperties properties, JsonMapper json) {
        return new KafkaAlertPublisher(properties, json);
    }
}
