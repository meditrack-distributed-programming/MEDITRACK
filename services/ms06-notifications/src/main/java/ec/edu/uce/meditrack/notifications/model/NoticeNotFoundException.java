package ec.edu.uce.meditrack.notifications.model;

/**
 * The caller has no notice with that identifier. A notice of another person is reported the same
 * way, so nobody learns whether it exists.
 */
public class NoticeNotFoundException extends RuntimeException {

    public NoticeNotFoundException() {
        super("Notice not found");
    }
}
