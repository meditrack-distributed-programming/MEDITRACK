package ec.edu.uce.meditrack.referrals.domain;

/** The person has the wrong role or belongs to the wrong facility for this action. */
public class ActionNotAllowedException extends RuntimeException {

    public ActionNotAllowedException(String message) {
        super(message);
    }
}
