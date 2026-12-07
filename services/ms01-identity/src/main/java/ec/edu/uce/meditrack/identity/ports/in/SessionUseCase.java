package ec.edu.uce.meditrack.identity.ports.in;

import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.domain.SessionTokens;

/** Keeps a signed-in person's session alive without asking for the password again. */
public interface SessionUseCase {

    /**
     * Opens a session after a successful sign-in.
     *
     * @return the first refresh token of the session
     */
    String start(String username);

    /**
     * Exchanges a refresh token for a new access token and a new refresh token.
     *
     * @throws InvalidCredentialsException if the token is unknown, expired or already used; a used
     *     token closes the whole session, because it was copied
     */
    SessionTokens refresh(String refreshToken);

    /** Closes the session of the token. An unknown token is ignored. */
    void end(String refreshToken);
}
