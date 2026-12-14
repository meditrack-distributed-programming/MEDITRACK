package ec.edu.uce.meditrack.referrals;

import ec.edu.uce.meditrack.referrals.application.OutboxRelayService;
import ec.edu.uce.meditrack.referrals.application.RaiseOverdueAlertsService;
import ec.edu.uce.meditrack.referrals.application.ResubmitReferralService;
import ec.edu.uce.meditrack.referrals.application.ReviewReferralService;
import ec.edu.uce.meditrack.referrals.application.SubmitReferralService;
import ec.edu.uce.meditrack.referrals.ports.in.RaiseOverdueAlerts;
import ec.edu.uce.meditrack.referrals.ports.in.RelayOutbox;
import ec.edu.uce.meditrack.referrals.ports.in.ResubmitReferral;
import ec.edu.uce.meditrack.referrals.ports.in.SubmitReferral;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.EventPublisher;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.OutboxRelayStore;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueAlerts;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueEventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import ec.edu.uce.meditrack.referrals.query.ReferralQueries;
import ec.edu.uce.meditrack.referrals.query.ReferralReadStore;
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
    SubmitReferral submitReferral(
            ReferralRepository referrals,
            FacilityCatalogPort catalog,
            EventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock) {
        return new SubmitReferralService(referrals, catalog, outbox, unitOfWork, clock, UUID::randomUUID);
    }

    /** One object receives, accepts, returns and closes: it is injected by each interface. */
    @Bean
    ReviewReferralService reviewReferral(
            ReferralRepository referrals, EventOutbox outbox, UnitOfWork unitOfWork, Clock clock) {
        return new ReviewReferralService(referrals, outbox, unitOfWork, clock, UUID::randomUUID);
    }

    /** Publishes the events of the outbox to Kafka. It does nothing while Kafka is not configured. */
    @Bean
    RelayOutbox relayOutbox(
            OutboxRelayStore store, EventPublisher publisher, UnitOfWork unitOfWork, Clock clock) {
        return new OutboxRelayService(store, publisher, unitOfWork, clock);
    }

    /**
     * Raises the alert of a referral that nobody received in time. The window is 24 hours; QA
     * shortens it to a few minutes so the alert can be shown. It only moves the moment of the alert:
     * the deadline that the API shows stays 24 hours.
     */
    @Bean
    RaiseOverdueAlerts raiseOverdueAlerts(
            OverdueAlerts alerts,
            OverdueEventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock,
            @Value("${meditrack.overdue.receipt-window:24h}") Duration window) {
        return new RaiseOverdueAlertsService(alerts, outbox, unitOfWork, clock, window, UUID::randomUUID);
    }

    @Bean
    ResubmitReferral resubmitReferral(
            ReferralRepository referrals,
            FacilityCatalogPort catalog,
            EventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock) {
        return new ResubmitReferralService(referrals, catalog, outbox, unitOfWork, clock, UUID::randomUUID);
    }

    /** Reads referrals from the read model, never from the tables of the commands. */
    @Bean
    ReferralQueries referralQueries(ReferralReadStore store) {
        return new ReferralQueries(store);
    }
}
