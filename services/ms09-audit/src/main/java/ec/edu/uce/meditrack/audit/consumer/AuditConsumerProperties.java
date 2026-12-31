package ec.edu.uce.meditrack.audit.consumer;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the events are read from.
 *
 * @param bootstrapServers Kafka; empty = the consumer does not run and nothing is recorded
 * @param groupId the consumer group; its committed position is where the service continues
 * @param sources the audited topics, each with the service that publishes it
 */
@ConfigurationProperties("meditrack.audit")
record AuditConsumerProperties(
        @DefaultValue("") String bootstrapServers,
        @DefaultValue("meditrack-ms09-audit") String groupId,
        List<Source> sources) {

    AuditConsumerProperties {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    boolean configured() {
        return !bootstrapServers.isBlank() && !sources.isEmpty();
    }

    List<String> topics() {
        return sources.stream().map(Source::topic).toList();
    }

    Source sourceOf(String topic) {
        return sources.stream().filter(source -> source.topic().equals(topic)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Topic not configured: " + topic));
    }

    /**
     * One audited topic.
     *
     * @param topic the Kafka topic, for example {@code meditrack.referrals.v1}
     * @param service the service that publishes it, for example {@code ms03}
     * @param resourceType what its events are about, for example {@code referral}
     */
    record Source(String topic, String service, String resourceType) {}
}
