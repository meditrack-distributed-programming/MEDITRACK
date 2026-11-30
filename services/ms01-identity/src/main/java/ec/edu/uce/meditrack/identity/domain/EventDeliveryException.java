package ec.edu.uce.meditrack.identity.domain;

/** The receiver of the events did not accept an event, or could not be reached in time. */
public class EventDeliveryException extends RuntimeException {

    public EventDeliveryException(String reason) {
        super(reason);
    }

    public EventDeliveryException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
