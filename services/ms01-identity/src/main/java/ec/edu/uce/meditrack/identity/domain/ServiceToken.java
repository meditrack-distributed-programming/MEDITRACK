package ec.edu.uce.meditrack.identity.domain;

import java.util.Set;

/** A token issued to a machine client, with the permissions it carries. */
public record ServiceToken(AccessToken token, Set<String> scopes) {

    public ServiceToken {
        scopes = Set.copyOf(scopes);
    }
}
