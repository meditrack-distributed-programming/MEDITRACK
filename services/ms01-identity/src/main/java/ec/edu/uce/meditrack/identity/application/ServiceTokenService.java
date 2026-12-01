package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.ClientCredentials;
import ec.edu.uce.meditrack.identity.domain.InvalidClientException;
import ec.edu.uce.meditrack.identity.domain.InvalidScopeException;
import ec.edu.uce.meditrack.identity.domain.ServiceClient;
import ec.edu.uce.meditrack.identity.domain.ServiceToken;
import ec.edu.uce.meditrack.identity.ports.in.IssueServiceTokenUseCase;
import ec.edu.uce.meditrack.identity.ports.out.SecretHasherPort;
import ec.edu.uce.meditrack.identity.ports.out.ServiceClientRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.ServiceTokenIssuerPort;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Client credentials grant: authenticates a machine client and issues its token. */
public class ServiceTokenService implements IssueServiceTokenUseCase {

    private final ServiceClientRepositoryPort clients;
    private final SecretHasherPort hasher;
    private final ServiceTokenIssuerPort tokens;
    // Compared when the client does not exist, so that both refusals take the same time
    private final String unknownClientHash;

    public ServiceTokenService(ServiceClientRepositoryPort clients, SecretHasherPort hasher,
            ServiceTokenIssuerPort tokens) {
        this.clients = clients;
        this.hasher = hasher;
        this.tokens = tokens;
        this.unknownClientHash = hasher.hash(UUID.randomUUID().toString());
    }

    @Override
    public ServiceToken issue(ClientCredentials credentials, Set<String> requestedScopes) {
        Optional<ServiceClient> found = clients.findByClientId(credentials.clientId());
        String hash = found.map(ServiceClient::secretHash).orElse(unknownClientHash);
        boolean secretMatches = credentials.secretFits()
                && hasher.matches(credentials.clientSecret(), hash);
        ServiceClient client = found
                .filter(candidate -> secretMatches && candidate.active())
                .orElseThrow(InvalidClientException::new);

        Set<String> scopes = requestedScopes.isEmpty() ? client.scopes() : requestedScopes;
        if (!client.scopes().containsAll(scopes)) {
            throw new InvalidScopeException();
        }
        return new ServiceToken(tokens.issueService(client.clientId(), scopes), scopes);
    }
}
