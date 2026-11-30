package ec.edu.uce.meditrack.identity.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * The stored state of the verification of one account.
 *
 * @param accountId account to activate
 * @param username user name of the account
 * @param email verified address
 * @param expiresAt end of the validity of the token
 * @param verifiedAt when the link was used, or {@code null} while it was not
 */
public record EmailVerification(
        UUID accountId, String username, String email, Instant expiresAt, Instant verifiedAt) {

    public boolean usableAt(Instant now) {
        return verifiedAt == null && now.isBefore(expiresAt);
    }

    @Override
    public String toString() {
        return "EmailVerification[accountId=" + accountId + ", verifiedAt=" + verifiedAt + "]";
    }
}
