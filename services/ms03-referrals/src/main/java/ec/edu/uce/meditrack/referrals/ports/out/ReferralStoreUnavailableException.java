package ec.edu.uce.meditrack.referrals.ports.out;

/** The database did not answer. Nothing was changed. The cause is kept only for the logs. */
public class ReferralStoreUnavailableException extends RuntimeException {

    public ReferralStoreUnavailableException(Throwable cause) {
        super("Referral store unavailable", cause);
    }
}
