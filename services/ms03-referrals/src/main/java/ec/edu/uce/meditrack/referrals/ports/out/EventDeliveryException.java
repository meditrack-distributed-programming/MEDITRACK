package ec.edu.uce.meditrack.referrals.ports.out;

/** The message broker did not confirm an event in time or refused it. The event stays in the outbox. */
public class EventDeliveryException extends RuntimeException {

    public EventDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
