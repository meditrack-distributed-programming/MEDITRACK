package ec.edu.uce.meditrack.identity.domain;

/**
 * The verification link is unknown, expired or already used. The three cases are reported the same
 * way.
 */
public class InvalidVerificationException extends RuntimeException {

    public InvalidVerificationException() {
        super("Invalid or expired verification link");
    }
}
