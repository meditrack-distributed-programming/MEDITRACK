package ec.edu.uce.meditrack.notifications.model;

/** The idempotency key was already used for a request with a different content. */
public class IdempotencyKeyConflictException extends RuntimeException {

    public IdempotencyKeyConflictException() {
        super("Idempotency-Key already used with a different request");
    }
}
