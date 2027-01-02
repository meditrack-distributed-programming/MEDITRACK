package ec.edu.uce.meditrack.tracking;

import ec.edu.uce.meditrack.tracking.application.TrackReferralService;
import ec.edu.uce.meditrack.tracking.ports.in.TrackReferral;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds the use cases. The use cases know no framework, so this is the only place where they meet
 * the ports and the adapters that implement them.
 */
@Configuration(proxyBeanMethods = false)
class UseCaseConfiguration {

    @Bean
    TrackReferral trackReferral(ReferralTrackingStore store) {
        return new TrackReferralService(store);
    }
}
