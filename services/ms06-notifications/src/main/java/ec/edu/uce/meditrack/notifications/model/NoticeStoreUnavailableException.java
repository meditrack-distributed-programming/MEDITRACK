package ec.edu.uce.meditrack.notifications.model;

/** The database of the notices did not answer or refused the request. */
public class NoticeStoreUnavailableException extends RuntimeException {

    public NoticeStoreUnavailableException(Throwable cause) {
        super("Notice store unavailable", cause);
    }
}
