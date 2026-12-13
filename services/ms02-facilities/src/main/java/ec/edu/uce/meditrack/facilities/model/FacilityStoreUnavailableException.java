package ec.edu.uce.meditrack.facilities.model;

/** The database did not answer. Nothing was changed. The cause is kept only for the logs. */
public class FacilityStoreUnavailableException extends RuntimeException {

    public FacilityStoreUnavailableException(Throwable cause) {
        super("Facility store unavailable", cause);
    }
}
