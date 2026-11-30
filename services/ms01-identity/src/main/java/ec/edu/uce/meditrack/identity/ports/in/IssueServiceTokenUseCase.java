package ec.edu.uce.meditrack.identity.ports.in;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.ClientCredentials;
import ec.edu.uce.meditrack.identity.domain.InvalidClientException;
import ec.edu.uce.meditrack.identity.domain.InvalidScopeException;
import ec.edu.uce.meditrack.identity.domain.ServiceToken;
import java.util.Set;

/** Gives a machine client a short-lived token limited to its permissions. */
public interface IssueServiceTokenUseCase {

    /**
     * @param requestedScopes permissions asked for; empty to receive all those of the client
     * @throws InvalidClientException if the client cannot be authenticated
     * @throws InvalidScopeException if a requested permission is not one of the client
     * @throws AccountStoreUnavailableException if the clients cannot be read
     */
    ServiceToken issue(ClientCredentials credentials, Set<String> requestedScopes);
}
