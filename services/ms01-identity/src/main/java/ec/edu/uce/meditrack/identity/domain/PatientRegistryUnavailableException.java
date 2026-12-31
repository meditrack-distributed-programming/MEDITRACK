package ec.edu.uce.meditrack.identity.domain;

/**
 * The patient registry (MS-11) cannot answer: it is unreachable, too slow, its circuit breaker is
 * open, or it refused the service token of MS-01. The registration is undone and can be tried later.
 */
public class PatientRegistryUnavailableException extends RuntimeException {

    public PatientRegistryUnavailableException(String reason, Throwable cause) {
        super("Patient registry unavailable: " + reason, cause);
    }
}
