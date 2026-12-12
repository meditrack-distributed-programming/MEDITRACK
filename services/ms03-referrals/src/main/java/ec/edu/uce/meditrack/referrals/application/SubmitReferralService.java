package ec.edu.uce.meditrack.referrals.application;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.AuthorizationCode;
import ec.edu.uce.meditrack.referrals.domain.DestinationNotAvailableException;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.PatientId;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.in.SubmitReferral;
import ec.edu.uce.meditrack.referrals.ports.in.SubmitReferralCommand;
import ec.edu.uce.meditrack.referrals.ports.out.CatalogFacility;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEventType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Sends a referral. The order matters:
 *
 * <ol>
 *   <li>who asks and what they wrote are checked first, with no call to anybody;
 *   <li>the catalog is asked about both facilities, outside any transaction, so a slow catalog never
 *       holds a database connection;
 *   <li>the referral and its event are written together, or not at all.
 * </ol>
 */
public final class SubmitReferralService implements SubmitReferral {

    private final ReferralRepository referrals;
    private final FacilityCatalogPort catalog;
    private final EventOutbox outbox;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final Supplier<UUID> ids;

    public SubmitReferralService(
            ReferralRepository referrals,
            FacilityCatalogPort catalog,
            EventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock,
            Supplier<UUID> ids) {
        this.referrals = referrals;
        this.catalog = catalog;
        this.outbox = outbox;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
        this.ids = ids;
    }

    @Override
    public Referral submit(Actor physician, SubmitReferralCommand command, String correlationId) {
        Referral.requireCanSubmit(physician);
        PatientId patient = new PatientId(command.patientId());
        FacilityId destinationId = new FacilityId(command.destinationFacilityId());
        AuthorizationCode code = command.authorizationCode() == null
                ? null : new AuthorizationCode(command.authorizationCode());
        if (destinationId.equals(physician.facilityId())) {
            throw new InvalidReferralException("The destination must differ from the origin");
        }

        CatalogFacility destination = catalog.findById(destinationId)
                .filter(CatalogFacility::canReceiveReferrals)
                .orElseThrow(() -> new DestinationNotAvailableException(
                        "The destination does not exist, is not active or does not offer traumatology"));
        CatalogFacility origin = catalog.findById(physician.facilityId())
                .orElseThrow(() -> new InvalidReferralException(
                        "The facility of the physician is not in the catalog"));
        ReferralType type = origin.networkId().equals(destination.networkId())
                ? ReferralType.INTERNAL : ReferralType.EXTERNAL;

        Instant now = clock.instant();
        Referral referral = Referral.submit(
                ids.get(), physician, patient, destinationId, type, code, command.summary(), now);
        ReferralEvent event = new ReferralEvent(
                ids.get(), ReferralEventType.SUBMITTED, referral, physician, null, now, correlationId);

        return unitOfWork.run(() -> {
            referrals.add(referral);
            outbox.append(event);
            return referral;
        });
    }
}
