package ec.edu.uce.meditrack.referrals.ports.in;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.Referral;

/** Use case: a physician sends a patient to another facility. */
public interface SubmitReferral {

    /**
     * Creates the referral in status SUBMITTED, version 1, and records its event.
     *
     * @param physician who sends it; the origin is the facility of the physician
     * @param correlationId the id of the request, written in the event
     * @throws ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException if the actor is not a
     *     physician
     * @throws ec.edu.uce.meditrack.referrals.domain.InvalidReferralException if a value breaks a rule
     * @throws ec.edu.uce.meditrack.referrals.domain.DestinationNotAvailableException if the
     *     destination cannot receive referrals
     * @throws ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogUnavailableException if the
     *     catalog does not answer; nothing is stored
     */
    Referral submit(Actor physician, SubmitReferralCommand command, String correlationId);
}
