package ec.edu.uce.meditrack.referrals.domain;

/** A value breaks a rule of the referral, for example the same origin and destination. */
public class InvalidReferralException extends RuntimeException {

    public InvalidReferralException(String message) {
        super(message);
    }
}
