package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import java.util.Optional;
import java.util.UUID;

/**
 * The MediTrack accounts and their assignments. Every operation throws {@link
 * AccountStoreUnavailableException} if the store cannot answer.
 */
public interface AccountRepositoryPort {

    Optional<Account> findByDirectoryId(UUID directoryId);

    Optional<Account> findByUsername(String username);

    /**
     * Links an account with its directory identifier, only if it has none yet.
     *
     * @return whether this call created the link
     */
    boolean bindDirectoryId(UUID accountId, UUID directoryId);
}
