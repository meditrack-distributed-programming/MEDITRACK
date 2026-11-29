package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;

/** Creates signed access tokens. */
public interface TokenIssuerPort {

    AccessToken issue(Account account);
}
