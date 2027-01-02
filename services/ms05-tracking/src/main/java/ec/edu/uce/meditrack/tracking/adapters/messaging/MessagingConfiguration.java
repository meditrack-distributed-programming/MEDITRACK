package ec.edu.uce.meditrack.tracking.adapters.messaging;

import ec.edu.uce.meditrack.tracking.ports.in.TrackReferral;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds the consumer of the referral events and the publisher of the alerts: the DeadlineExceeded
 * event in Kafka, then the live notice in MQTT.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({MessagingProperties.class, LiveAlertProperties.class})
class MessagingConfiguration {

    @Bean
    ReferralEventConsumer referralEventConsumer(MessagingProperties properties, TrackReferral trackReferral,
            JsonMapper json) {
        return new ReferralEventConsumer(properties, trackReferral, new ReferralEventParser(json));
    }

    @Bean
    AlertFanOut alertPublisher(MessagingProperties properties, LiveAlertProperties live, JsonMapper json) {
        return new AlertFanOut(new KafkaAlertPublisher(properties, json), new MqttAlertPublisher(live, json));
    }
}
