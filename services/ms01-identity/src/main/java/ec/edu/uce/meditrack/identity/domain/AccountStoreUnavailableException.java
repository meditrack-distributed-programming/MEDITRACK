package ec.edu.uce.meditrack.identity.domain;

/** The accounts cannot be read or written, so a registration cannot be completed. */
public class AccountStoreUnavailableException extends RuntimeException {

    public AccountStoreUnavailableException(Throwable cause) {
        super("Account store unavailable", cause);
    }
}
