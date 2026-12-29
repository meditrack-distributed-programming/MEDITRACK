package ec.edu.uce.meditrack.identity.ports.in;

import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import java.util.UUID;

/** Self-registration of patients. Only the {@code PATIENT} role can be obtained this way. */
public interface RegisterPatientUseCase {

    /**
     * Creates the account in the directory and a pending MediTrack account, and records the event
     * that sends the verification email.
     *
     * @return identifier of the new account: the objectGUID of its directory account, which
     *     Keycloak puts in the {@code sub} claim of the tokens
     */
    UUID register(PatientRegistration registration);
}
