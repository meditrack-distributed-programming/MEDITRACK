package ec.edu.uce.meditrack.identity.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A patient account waiting for the verification of its email address. It cannot sign in yet.
 *
 * @param accountId objectGUID of the account created in Active Directory; Keycloak puts the same
 *     value in the {@code sub} claim of the tokens of the patient
 * @param username user name, in lowercase
 * @param email address to verify
 * @param tokenHash SHA-256 of the verification token, in hexadecimal; the token itself is not stored
 * @param expiresAt end of the validity of the token
 * @param patientId id of the profile in the patient registry (MS-11), so an expired registration
 *     can remove it; {@code null} for registrations made before the registration Saga (US-63)
 */
public record PendingPatient(
        UUID accountId,
        String username,
        String email,
        String tokenHash,
        Instant expiresAt,
        String patientId) {

    @Override
    public String toString() {
        return "PendingPatient[accountId=" + accountId + ", username=" + username + "]";
    }
}
