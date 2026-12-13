package ec.edu.uce.meditrack.referrals.ports.in;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import java.util.UUID;

/** Use case: a physician of the origin corrects a returned referral and sends it again. */
public interface ResubmitReferral {

    /**
     * Moves the referral from RETURNED to SUBMITTED with its version one higher. The destination and
     * the type are checked again, as when a referral is sent. The history keeps every earlier entry.
     *
     * @throws ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException if there is no such
     *     referral
     * @throws ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException if the actor is not a
     *     physician of the origin facility
     * @throws ec.edu.uce.meditrack.referrals.domain.InvalidTransitionException if the referral is not
     *     RETURNED
     * @throws ec.edu.uce.meditrack.referrals.domain.InvalidReferralException if a value breaks a rule
     * @throws ec.edu.uce.meditrack.referrals.domain.DestinationNotAvailableException if the
     *     destination cannot receive referrals
     * @throws ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogUnavailableException if the
     *     catalog does not answer; nothing is stored
     * @throws ec.edu.uce.meditrack.referrals.ports.out.ReferralConflictException if somebody else
     *     changed the referral in the meantime
     */
    Referral resubmit(
            Actor physician, UUID referralId, ResubmitReferralCommand command, String correlationId);
}
