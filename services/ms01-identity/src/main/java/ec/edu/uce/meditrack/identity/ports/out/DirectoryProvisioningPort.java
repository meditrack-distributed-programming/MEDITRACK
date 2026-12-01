package ec.edu.uce.meditrack.identity.ports.out;

import java.util.UUID;

/**
 * Creation of patient accounts in the directory, with a service account whose rights are limited to
 * the patients organizational unit. It is separate from {@link DirectoryPort}, which only reads.
 */
public interface DirectoryProvisioningPort {

    /**
     * Creates an enabled user with that password in the patients organizational unit.
     *
     * @return the objectGUID of the new account
     * @throws ec.edu.uce.meditrack.identity.domain.UsernameTakenException if the name is in use
     * @throws ec.edu.uce.meditrack.identity.domain.WeakPasswordException if the password policy
     *     refuses the password; nothing is left in the directory
     * @throws ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException if the directory
     *     cannot answer
     */
    UUID createPatient(String username, String password);

    /** Same as {@link #createPatient(String, String)}, also storing the name of the person. */
    default UUID createPatient(String username, String password, String givenName, String surname) {
        return createPatient(username, password);
    }

    /** Removes a patient account created by {@link #createPatient}; used to undo a registration. */
    void deletePatient(String username);
}
