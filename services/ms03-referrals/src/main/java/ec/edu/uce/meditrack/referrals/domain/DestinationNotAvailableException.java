package ec.edu.uce.meditrack.referrals.domain;

/**
 * The destination cannot receive the referral: it is not in the catalog, it was deactivated or it
 * does not offer traumatology.
 */
public class DestinationNotAvailableException extends RuntimeException {

    public DestinationNotAvailableException(String message) {
        super(message);
    }
}
