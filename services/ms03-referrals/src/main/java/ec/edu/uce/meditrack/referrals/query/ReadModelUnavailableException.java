package ec.edu.uce.meditrack.referrals.query;

/**
 * The read model does not answer: it is not reachable, it took too long or its circuit breaker is
 * open. Nothing is lost: the commands keep working and the events wait in Kafka.
 */
public class ReadModelUnavailableException extends RuntimeException {

    public ReadModelUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
