package ec.edu.uce.meditrack.identity.ports.in;

import java.util.Set;

/** Creates a machine client, or updates its secret and permissions. */
public interface RegisterServiceClientUseCase {

    /**
     * @return whether something changed
     * @throws IllegalArgumentException if the identifier, the secret or the permissions are not
     *     acceptable; the message never contains the secret
     */
    boolean register(String clientId, String secret, Set<String> scopes);
}
