package ec.edu.uce.meditrack.patients.model;

/** The database did not answer. Nothing was changed. The cause is kept only for the logs. */
public class PatientStoreUnavailableException extends RuntimeException {

    public PatientStoreUnavailableException(Throwable cause) {
        super("Patient store unavailable", cause);
    }
}
