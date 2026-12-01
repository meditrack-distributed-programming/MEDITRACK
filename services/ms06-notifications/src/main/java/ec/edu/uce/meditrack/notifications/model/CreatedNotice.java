package ec.edu.uce.meditrack.notifications.model;

/**
 * Result of a request to create a notice.
 *
 * @param notice the notice, new or created by an earlier request with the same key
 * @param replayed {@code true} when the request repeated an earlier one and nothing was written
 */
public record CreatedNotice(Notice notice, boolean replayed) {}
