package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.ClientCredentials;
import ec.edu.uce.meditrack.identity.domain.ServiceClient;
import ec.edu.uce.meditrack.identity.ports.in.RegisterServiceClientUseCase;
import ec.edu.uce.meditrack.identity.ports.out.SecretHasherPort;
import ec.edu.uce.meditrack.identity.ports.out.ServiceClientRepositoryPort;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Keeps a machine client in line with its configured secret and permissions. */
public class RegisterServiceClientService implements RegisterServiceClientUseCase {

    /** A generated secret of this length cannot be guessed. */
    static final int MIN_SECRET_LENGTH = 32;

    private static final Pattern CLIENT_ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    private static final Pattern SCOPE = Pattern.compile("[a-z]+(:[a-z]+)*");

    private final ServiceClientRepositoryPort clients;
    private final SecretHasherPort hasher;

    public RegisterServiceClientService(
            ServiceClientRepositoryPort clients, SecretHasherPort hasher) {
        this.clients = clients;
        this.hasher = hasher;
    }

    @Override
    public boolean register(String clientId, String secret, Set<String> scopes) {
        validate(clientId, secret, scopes);
        Optional<ServiceClient> existing = clients.findByClientId(clientId);
        boolean unchanged = existing
                .filter(client -> client.scopes().equals(scopes)
                        && hasher.matches(secret, client.secretHash()))
                .isPresent();
        if (unchanged) {
            return false;
        }
        // A client that was disabled stays disabled when its secret changes
        boolean active = existing.map(ServiceClient::active).orElse(true);
        clients.save(new ServiceClient(clientId, hasher.hash(secret), scopes, active));
        return true;
    }

    private static void validate(String clientId, String secret, Set<String> scopes) {
        if (clientId == null || !CLIENT_ID.matcher(clientId).matches()) {
            throw new IllegalArgumentException(
                    "A client identifier uses lowercase letters, digits and hyphens");
        }
        if (secret == null || secret.length() < MIN_SECRET_LENGTH
                || !new ClientCredentials(clientId, secret).secretFits()) {
            throw new IllegalArgumentException("The secret of the client " + clientId
                    + " needs at least " + MIN_SECRET_LENGTH + " characters and at most "
                    + ClientCredentials.MAX_SECRET_BYTES + " bytes");
        }
        if (scopes.isEmpty() || !scopes.stream().allMatch(s -> SCOPE.matcher(s).matches())) {
            throw new IllegalArgumentException(
                    "The client " + clientId + " needs valid permissions, such as area:action");
        }
    }
}
