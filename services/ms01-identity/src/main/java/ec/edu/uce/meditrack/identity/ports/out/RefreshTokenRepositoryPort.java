package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.RefreshToken;
import java.util.Optional;
import java.util.UUID;

/**
 * The refresh tokens, stored by their hash. Every operation throws {@link
 * AccountStoreUnavailableException} if the store cannot answer.
 */
public interface RefreshTokenRepositoryPort {

    void save(RefreshToken token);

    Optional<RefreshToken> findByHash(String hash);

    /**
     * Marks a token as used, only if it was not used yet.
     *
     * @return whether this call marked it, so two requests cannot exchange the same token
     */
    boolean markUsed(String hash);

    /** Marks every token of a session as used, which closes the session. */
    void closeFamily(UUID familyId);
}
