package ec.edu.uce.meditrack.identity.domain;

/** The accounts cannot be read or written, so nothing can be decided about a sign-in. */
public class AccountStoreUnavailableException extends RuntimeException {

    public AccountStoreUnavailableException(Throwable cause) {
        super("Account store unavailable", cause);
    }
}
