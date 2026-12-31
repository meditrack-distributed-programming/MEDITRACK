package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import java.util.UUID;

/**
 * Creation of patient accounts in the directory, with a service account whose rights are limited to
 * the patients organizational unit and to the patient group. It is separate from
 * {@link DirectoryPort}, which only reads. The directory is the only source of the people: the
 * account carries its email, its patient id and its role (the patient group).
 */
public interface DirectoryProvisioningPort {

    /**
     * Creates a disabled user with that password, email and patient id in the patients
     * organizational unit, and adds it to the patient group. Nothing is left in the directory when
     * any step fails.
     *
     * @return the objectGUID of the new account
     * @throws ec.edu.uce.meditrack.identity.domain.UsernameTakenException if the name is in use
     * @throws ec.edu.uce.meditrack.identity.domain.WeakPasswordException if the password policy
     *     refuses the password
     * @throws ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException if the directory
     *     cannot answer
     */
    UUID createPatient(PatientRegistration registration, String patientId);

    /** Lets a patient created by {@link #createPatient} sign in, once the email is verified. */
    void enablePatient(String username);

    /**
     * Removes a patient account created by {@link #createPatient}; used to undo a registration. The
     * account is removed only if it holds that patient id, so undoing a registration whose account
     * was never confirmed cannot remove the account of another person with the same name. A missing
     * account counts as removed.
     *
     * @param patientId the patient id given to {@link #createPatient}; {@code null} for registrations
     *     made before the registration Saga, whose account is removed without this check
     */
    void deletePatient(String username, String patientId);
}
