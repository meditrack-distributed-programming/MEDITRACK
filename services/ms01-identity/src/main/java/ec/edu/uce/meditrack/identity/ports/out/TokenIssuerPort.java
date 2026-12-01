package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;

/** Creates signed access tokens. */
public interface TokenIssuerPort {

    /**
     * Creates the access token of a person.
     *
     * @param name full name from the directory, or {@code null}
     */
    AccessToken issue(Account account, String name);

    default AccessToken issue(Account account) {
        return issue(account, null);
    }
}
