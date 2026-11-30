package ec.edu.uce.meditrack.identity.domain;

/** The password does not meet the password policy of the directory. */
public class WeakPasswordException extends RuntimeException {

    public WeakPasswordException() {
        super("The password does not meet the password policy");
    }
}
