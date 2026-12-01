package ec.edu.uce.meditrack.identity.ports.in;

/** Activation of a pending patient account with the link sent by email. */
public interface VerifyEmailUseCase {

    /**
     * Activates the account of the link.
     *
     * @param token value of the link
     * @throws ec.edu.uce.meditrack.identity.domain.InvalidVerificationException when the token is
     *     unknown, expired or already used
     */
    void verify(String token);
}
