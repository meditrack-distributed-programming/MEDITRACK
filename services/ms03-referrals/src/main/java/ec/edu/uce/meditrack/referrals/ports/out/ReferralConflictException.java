package ec.edu.uce.meditrack.referrals.ports.out;

/**
 * The referral was changed by somebody else after it was read, or it already exists. Nothing was
 * saved. The caller may read the referral again and decide what to do.
 */
public class ReferralConflictException extends RuntimeException {

    public ReferralConflictException(String message) {
        super(message);
    }
}
