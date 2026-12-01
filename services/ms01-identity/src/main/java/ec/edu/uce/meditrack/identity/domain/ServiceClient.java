package ec.edu.uce.meditrack.identity.domain;

import java.util.Objects;
import java.util.Set;

/**
 * A machine client, such as an automation, that may obtain service tokens.
 *
 * @param clientId public identifier of the client
 * @param secretHash hash of its secret; the secret itself is never stored
 * @param scopes permissions that its tokens may carry
 * @param active whether it may still obtain tokens
 */
public record ServiceClient(String clientId, String secretHash, Set<String> scopes, boolean active) {

    public ServiceClient {
        Objects.requireNonNull(clientId, "clientId");
        Objects.requireNonNull(secretHash, "secretHash");
        scopes = Set.copyOf(scopes);
    }

    @Override
    public String toString() {
        return "ServiceClient[clientId=" + clientId + ", secretHash=***, scopes=" + scopes
                + ", active=" + active + "]";
    }
}
