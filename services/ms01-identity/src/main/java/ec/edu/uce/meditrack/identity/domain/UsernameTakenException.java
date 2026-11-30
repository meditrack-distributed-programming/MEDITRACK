package ec.edu.uce.meditrack.identity.domain;

/**
 * The user name already belongs to an account, in MediTrack or in the directory. Nothing about that
 * account is reported.
 */
public class UsernameTakenException extends RuntimeException {

    public UsernameTakenException() {
        super("Username not available");
    }
}
