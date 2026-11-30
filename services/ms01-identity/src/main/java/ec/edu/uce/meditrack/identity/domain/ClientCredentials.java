package ec.edu.uce.meditrack.identity.domain;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Identifier and secret presented by a machine client. The secret is never part of the text form.
 */
public record ClientCredentials(String clientId, String clientSecret) {

    /** BCrypt reads no more than this many bytes of a secret. */
    public static final int MAX_SECRET_BYTES = 72;

    public ClientCredentials {
        Objects.requireNonNull(clientId, "clientId");
        Objects.requireNonNull(clientSecret, "clientSecret");
    }

    public boolean secretFits() {
        return clientSecret.getBytes(StandardCharsets.UTF_8).length <= MAX_SECRET_BYTES;
    }

    @Override
    public String toString() {
        return "ClientCredentials[clientId=" + clientId + ", clientSecret=***]";
    }
}
