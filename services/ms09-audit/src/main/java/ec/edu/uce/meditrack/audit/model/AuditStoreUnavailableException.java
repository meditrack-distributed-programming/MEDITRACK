package ec.edu.uce.meditrack.audit.model;

/** The database of the trail did not answer in time. The API answers 503 and says nothing more. */
public class AuditStoreUnavailableException extends RuntimeException {

    public AuditStoreUnavailableException(Throwable cause) {
        super("Audit store unavailable", cause);
    }
}
