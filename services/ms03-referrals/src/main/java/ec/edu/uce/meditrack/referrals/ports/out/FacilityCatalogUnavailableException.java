package ec.edu.uce.meditrack.referrals.ports.out;

/**
 * The catalog of facilities did not answer in time or answered with a failure. Nothing was stored,
 * and the caller gets 503.
 */
public class FacilityCatalogUnavailableException extends RuntimeException {

    public FacilityCatalogUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
