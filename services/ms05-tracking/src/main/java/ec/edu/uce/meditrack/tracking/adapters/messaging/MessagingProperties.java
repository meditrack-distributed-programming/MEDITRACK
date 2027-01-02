package ec.edu.uce.meditrack.tracking.adapters.messaging;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the events are read from and where the alerts are sent.
 *
 * @param bootstrapServers Kafka; empty = the consumer does not run and no alert can be sent
 * @param groupId the consumer group; its committed position is where the service continues
 * @param topic the topic of the referral events of MS-03
 * @param deadlinesTopic the topic of the DeadlineExceeded events of MS-05
 * @param sendTimeout the time Kafka has to confirm one alert
 */
@ConfigurationProperties("meditrack.tracking")
record MessagingProperties(
        @DefaultValue("") String bootstrapServers,
        @DefaultValue("meditrack-ms05-tracking") String groupId,
        @DefaultValue("meditrack.referrals.v1") String topic,
        @DefaultValue("meditrack.deadlines.v1") String deadlinesTopic,
        @DefaultValue("5s") Duration sendTimeout) {

    boolean configured() {
        return !bootstrapServers.isBlank() && !topic.isBlank();
    }
}
