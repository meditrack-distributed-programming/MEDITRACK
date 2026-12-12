package ec.edu.uce.meditrack.referrals.domain;

/** The referral is in a status that does not allow the action. */
public class InvalidTransitionException extends RuntimeException {

    private final ReferralStatus status;

    public InvalidTransitionException(HistoryAction action, ReferralStatus status) {
        super("The referral is in status " + status + " and cannot be " + describe(action));
        this.status = status;
    }

    public ReferralStatus status() {
        return status;
    }

    private static String describe(HistoryAction action) {
        return switch (action) {
            case SUBMITTED -> "submitted";
            case RECEIVED -> "received";
            case ACCEPTED -> "accepted";
            case RETURNED -> "returned";
            case RESUBMITTED -> "resubmitted";
            case CLOSED -> "closed";
        };
    }
}
