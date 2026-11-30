package ec.edu.uce.meditrack.identity.domain;

/**
 * The client is unknown, disabled or sent a wrong secret. The three cases look the same to the
 * caller.
 */
public class InvalidClientException extends RuntimeException {

    public InvalidClientException() {
        super("Invalid client");
    }
}
