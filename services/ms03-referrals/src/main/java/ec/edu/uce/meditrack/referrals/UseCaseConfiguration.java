package ec.edu.uce.meditrack.referrals;

import ec.edu.uce.meditrack.referrals.application.ResubmitReferralService;
import ec.edu.uce.meditrack.referrals.application.ReviewReferralService;
import ec.edu.uce.meditrack.referrals.application.SubmitReferralService;
import ec.edu.uce.meditrack.referrals.ports.in.ResubmitReferral;
import ec.edu.uce.meditrack.referrals.ports.in.SubmitReferral;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.time.Clock;
import java.util.UUID;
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

    @Bean
    ResubmitReferral resubmitReferral(
            ReferralRepository referrals,
            FacilityCatalogPort catalog,
            EventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock) {
        return new ResubmitReferralService(referrals, catalog, outbox, unitOfWork, clock, UUID::randomUUID);
    }
}
