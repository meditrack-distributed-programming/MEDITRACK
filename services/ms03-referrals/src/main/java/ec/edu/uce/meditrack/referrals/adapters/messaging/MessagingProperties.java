package ec.edu.uce.meditrack.referrals.adapters.messaging;

import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where Kafka is and how long MS-03 waits for it.
 *
 * @param bootstrapServers address of the broker, for example {@code broker.meditrack.local:9092}; when
 *     it is empty the relay does not run and the events wait in the outbox
 * @param topic the topic of the referral events
 * @param sendTimeout time the broker has to confirm an event
 * @param circuitBreaker when to stop sending for a while
 */
@ConfigurationProperties("meditrack.kafka")
record MessagingProperties(
        @DefaultValue("") String bootstrapServers,
        @DefaultValue("meditrack.referrals.v1") String topic,
        @DefaultValue("5s") Duration sendTimeout,
        @DefaultValue CircuitBreakerSettings circuitBreaker) {

    boolean configured() {
        return !bootstrapServers.isBlank();
    }
}
