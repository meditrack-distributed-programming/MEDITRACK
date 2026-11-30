package ec.edu.uce.meditrack.identity.adapters.bootstrap;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The automation client of n8n.
 *
 * @param clientId identifier of the client
 * @param secret its secret, taken from a secret store; empty to leave the clients untouched
 * @param scopes permissions of its tokens
 */
@ConfigurationProperties("meditrack.n8n-client")
record ServiceClientProperties(
        @DefaultValue("n8n") String clientId,
        String secret,
        @DefaultValue("notifications:create") Set<String> scopes) {

    /** The secret never appears in the text form. */
    @Override
    public String toString() {
        return "ServiceClientProperties[clientId=" + clientId + ", secret=***, scopes=" + scopes
                + "]";
    }
}
