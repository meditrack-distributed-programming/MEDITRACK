package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the read model is and how it is built.
 *
 * @param opensearchUrl address of OpenSearch, for example {@code http://broker.meditrack.local:9200};
 *     when it is empty the queries answer 503 and the projector does not run
 * @param alias name that the queries use; it points to the index that is in use
 * @param bootstrapServers Kafka, where the events are read from; empty = the projector does not run
 * @param topic the topic of the referral events
 * @param groupId the consumer group of the projector; its committed position is where it continues
 * @param rebuildOnStart builds a new index from the whole topic before following it, then switches
 *     the alias to it. For a read model that was lost or has a new mapping
 * @param connectTimeout time to reach OpenSearch
 * @param requestTimeout time OpenSearch has to answer one request
 * @param circuitBreaker when to stop asking for a while
 */
@ConfigurationProperties("meditrack.readmodel")
record ReadModelProperties(
        @DefaultValue("") String opensearchUrl,
        @DefaultValue("referrals") String alias,
        @DefaultValue("") String bootstrapServers,
        @DefaultValue("meditrack.referrals.v1") String topic,
        @DefaultValue("ms03-referrals-read-model") String groupId,
        @DefaultValue("false") boolean rebuildOnStart,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration requestTimeout,
        @DefaultValue CircuitBreakerSettings circuitBreaker) {

    boolean searchConfigured() {
        return !opensearchUrl.isBlank();
    }

    boolean projectorConfigured() {
        return searchConfigured() && !bootstrapServers.isBlank();
    }
}
