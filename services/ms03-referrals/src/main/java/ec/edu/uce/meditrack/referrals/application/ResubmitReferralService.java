package ec.edu.uce.meditrack.referrals.application;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.AuthorizationCode;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.in.ResubmitReferral;
import ec.edu.uce.meditrack.referrals.ports.in.ResubmitReferralCommand;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEventType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.StoredReferral;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Sends a returned referral again. It follows the order of {@link SubmitReferralService}: who asks
 * and the status are checked first, then the catalog is asked (outside any transaction), and the
 * new state and its event are written together, or not at all. The referral keeps its old history
 * and its version grows by one.
 */
public final class ResubmitReferralService implements ResubmitReferral {

    private final ReferralRepository referrals;
    private final RouteFinder routes;
    private final EventOutbox outbox;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final Supplier<UUID> ids;

    public ResubmitReferralService(
            ReferralRepository referrals,
            FacilityCatalogPort catalog,
            EventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock,
            Supplier<UUID> ids) {
        this.referrals = referrals;
        this.routes = new RouteFinder(catalog);
        this.outbox = outbox;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
        this.ids = ids;
    }

    @Override
    public Referral resubmit(
            Actor physician, UUID referralId, ResubmitReferralCommand command, String correlationId) {
        StoredReferral stored = referrals.findById(referralId)
                .orElseThrow(() -> new ReferralNotFoundException(referralId));
        Referral current = stored.referral();
        current.requireCanResubmit(physician);

        FacilityId destinationId = command.destinationFacilityId() == null
                ? current.destinationFacilityId() : new FacilityId(command.destinationFacilityId());
        AuthorizationCode code = command.authorizationCode() == null
                ? null : new AuthorizationCode(command.authorizationCode());
        ReferralType type = routes.typeBetween(current.originFacilityId(), destinationId);

        Instant now = clock.instant();
        Referral changed = current.resubmit(physician, destinationId, type, code, command.summary(), now);
        ReferralEvent event = new ReferralEvent(
                ids.get(), ReferralEventType.RESUBMITTED, changed, physician, null, now, correlationId);

        return unitOfWork.run(() -> {
            referrals.update(changed, stored.lockVersion());
            outbox.append(event);
            return changed;
        });
    }
}
