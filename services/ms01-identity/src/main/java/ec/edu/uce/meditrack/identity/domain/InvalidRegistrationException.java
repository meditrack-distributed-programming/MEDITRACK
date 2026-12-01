package ec.edu.uce.meditrack.identity.domain;

/** A field of the registration has a wrong form. The message names the field, never its value. */
public class InvalidRegistrationException extends RuntimeException {

    public InvalidRegistrationException(String reason) {
        super(reason);
    }
}
