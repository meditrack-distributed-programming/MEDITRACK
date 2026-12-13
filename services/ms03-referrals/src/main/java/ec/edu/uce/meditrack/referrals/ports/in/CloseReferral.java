package ec.edu.uce.meditrack.referrals.ports.in;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import java.util.UUID;

/** Use case: the coordinator of the origin closes a referral the destination accepted. */
public interface CloseReferral {

    /**
     * Moves the referral from ACCEPTED to CLOSED. A closed referral accepts no more changes.
     *
     * @throws ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException if there is no such
     *     referral
     * @throws ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException if the actor is not the
     *     coordinator of the origin facility
     * @throws ec.edu.uce.meditrack.referrals.domain.InvalidTransitionException if the referral is not
     *     ACCEPTED
     * @throws ec.edu.uce.meditrack.referrals.ports.out.ReferralConflictException if somebody else
     *     changed the referral in the meantime
     */
    Referral close(Actor coordinator, UUID referralId, String correlationId);
}
