package ec.edu.uce.meditrack.identity.domain;

/** The client asked for a permission that it does not have. */
public class InvalidScopeException extends RuntimeException {

    public InvalidScopeException() {
        super("Invalid scope");
    }
}
