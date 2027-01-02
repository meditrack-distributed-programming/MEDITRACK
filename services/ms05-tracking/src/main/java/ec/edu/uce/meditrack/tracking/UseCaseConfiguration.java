package ec.edu.uce.meditrack.tracking;

import ec.edu.uce.meditrack.tracking.application.AuthorizeLiveAlertsService;
import ec.edu.uce.meditrack.tracking.application.CheckDeadlinesService;
import ec.edu.uce.meditrack.tracking.application.ListPendingReferralsService;
import ec.edu.uce.meditrack.tracking.application.TrackReferralService;
import ec.edu.uce.meditrack.tracking.domain.DeadlinePolicy;
import ec.edu.uce.meditrack.tracking.ports.in.AuthorizeLiveAlerts;
import ec.edu.uce.meditrack.tracking.ports.in.CheckDeadlines;
import ec.edu.uce.meditrack.tracking.ports.in.ListPendingReferrals;
import ec.edu.uce.meditrack.tracking.ports.in.TrackReferral;
import ec.edu.uce.meditrack.tracking.ports.out.AlertPublisher;
import ec.edu.uce.meditrack.tracking.ports.out.DeadlineAlerts;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds the use cases. The use cases know no framework, so this is the only place where they meet
 * the ports and the adapters that implement them.
 */
@Configuration(proxyBeanMethods = false)
class UseCaseConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    TrackReferral trackReferral(ReferralTrackingStore store) {
        return new TrackReferralService(store);
    }

    /** The limits of each stage: 72 hours by default, a few minutes in QA and in the tests. */
    @Bean
    DeadlinePolicy deadlinePolicy(
            @Value("${meditrack.deadlines.submitted:72h}") Duration submitted,
            @Value("${meditrack.deadlines.received:72h}") Duration received) {
        return new DeadlinePolicy(submitted, received);
    }

    @Bean
    CheckDeadlines checkDeadlines(ReferralTrackingStore tracking, DeadlineAlerts alerts, AlertPublisher publisher,
            DeadlinePolicy policy, Clock clock) {
        return new CheckDeadlinesService(tracking, alerts, publisher, policy, clock, UUID::randomUUID);
    }

    @Bean
    ListPendingReferrals listPendingReferrals(ReferralTrackingStore tracking, DeadlinePolicy policy, Clock clock) {
        return new ListPendingReferralsService(tracking, policy, clock);
    }

    @Bean
    AuthorizeLiveAlerts authorizeLiveAlerts() {
        return new AuthorizeLiveAlertsService();
    }
}
