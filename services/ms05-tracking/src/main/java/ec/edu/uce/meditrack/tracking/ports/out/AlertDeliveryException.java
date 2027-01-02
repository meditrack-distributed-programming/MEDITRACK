package ec.edu.uce.meditrack.tracking.ports.out;

/** The channel did not take an alert. The alert stays pending and the next check sends it again. */
public class AlertDeliveryException extends RuntimeException {

    public AlertDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
