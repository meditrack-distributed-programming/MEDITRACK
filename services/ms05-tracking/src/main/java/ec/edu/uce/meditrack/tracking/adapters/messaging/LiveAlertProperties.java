package ec.edu.uce.meditrack.tracking.adapters.messaging;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the live alerts are published: the MQTT plugin of RabbitMQ, with the own user of MS-05 that
 * may only publish on the alert channels.
 *
 * @param url the MQTT address, for example tcp://rabbitmq:1883; empty = no live alerts
 * @param username the user of MS-05 in the broker
 * @param password its password
 * @param timeout the time to connect and the time the broker has to confirm one alert
 */
@ConfigurationProperties("meditrack.mqtt")
record LiveAlertProperties(
        @DefaultValue("") String url,
        @DefaultValue("ms05-mqtt") String username,
        @DefaultValue("") String password,
        @DefaultValue("3s") Duration timeout) {

    boolean configured() {
        return !url.isBlank();
    }
}
