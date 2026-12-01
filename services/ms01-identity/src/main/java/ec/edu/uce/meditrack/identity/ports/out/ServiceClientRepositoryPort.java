package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.ServiceClient;
import java.util.Optional;

/**
 * The machine clients of MediTrack. Every operation throws {@link AccountStoreUnavailableException}
 * if the store cannot answer.
 */
public interface ServiceClientRepositoryPort {

    Optional<ServiceClient> findByClientId(String clientId);

    /** Creates the client or replaces the one with the same identifier. */
    void save(ServiceClient client);
}
