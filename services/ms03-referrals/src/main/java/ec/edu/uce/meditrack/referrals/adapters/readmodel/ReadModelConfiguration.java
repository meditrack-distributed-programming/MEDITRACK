package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.query.ReferralReadStore;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.json.JsonMapper;

/** Builds the read model, the projector that fills it and the breaker that protects the reads. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ReadModelProperties.class)
class ReadModelConfiguration {

    @Bean
    OpenSearchHttp openSearchHttp(ReadModelProperties properties, JsonMapper json) {
        return new OpenSearchHttp(properties, json);
    }

    @Bean
    ReadModelIndexes readModelIndexes(OpenSearchHttp http, ReadModelProperties properties, JsonMapper json) {
        return new ReadModelIndexes(http, json, properties.alias());
    }

    @Bean
    OpenSearchReferralReadStore openSearchReferralReadStore(OpenSearchHttp http, ReadModelIndexes indexes) {
        return new OpenSearchReferralReadStore(http, indexes);
    }

    /** The queries go through the breaker; only the projector uses the store directly. */
    @Bean
    @Primary
    ReferralReadStore referralReadStore(
            OpenSearchReferralReadStore store, ReadModelProperties properties, CircuitBreakerRegistry registry) {
        return new ResilientReferralReadStore(
                store, ResilientReferralReadStore.breaker(registry, properties.circuitBreaker()));
    }

    @Bean
    ReferralProjector referralProjector(ReadModelProperties properties, OpenSearchReferralReadStore store,
            ReadModelIndexes indexes, JsonMapper json) {
        return new ReferralProjector(properties, store, indexes, new ReferralEventParser(json));
    }
}
