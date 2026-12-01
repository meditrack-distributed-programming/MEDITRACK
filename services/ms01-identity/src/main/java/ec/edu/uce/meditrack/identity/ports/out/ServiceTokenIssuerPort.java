package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import java.util.Set;

/** Creates signed tokens for machine clients. */
public interface ServiceTokenIssuerPort {

    AccessToken issueService(String clientId, Set<String> scopes);
}
