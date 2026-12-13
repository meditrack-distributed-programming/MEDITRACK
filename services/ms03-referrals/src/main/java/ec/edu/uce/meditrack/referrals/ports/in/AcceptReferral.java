package ec.edu.uce.meditrack.referrals.ports.in;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import java.util.UUID;

/** Use case: the destination agrees to take the patient (RECEIVED to ACCEPTED). */
public interface AcceptReferral {

    /**
     * @param coordinator must be the receiving coordinator of the destination facility
     * @param correlationId the id of the request, written in the event
     * @throws ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException if there is no such
     *     referral
     * @throws ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException if the role or the
     *     facility is wrong
     * @throws ec.edu.uce.meditrack.referrals.domain.InvalidTransitionException if the referral is not
     *     RECEIVED
     */
    Referral accept(Actor coordinator, UUID referralId, String correlationId);
}
