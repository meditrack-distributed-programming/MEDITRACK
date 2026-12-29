package ec.edu.uce.meditrack.notifications.model;

import java.time.Instant;

/**
 * A notice in the inbox of one person.
 *
 * @param id identifier of the notice, ordered by the time it was created
 * @param recipientId subject of the access token of the person who receives it
 * @param type kind of notice, for example {@code WELCOME}
 * @param title short text shown in the list
 * @param message full text
 * @param createdAt when the notice was created
 * @param readAt when the recipient marked it as read; {@code null} while unread
 */
public record Notice(
        String id,
        String recipientId,
        String type,
        String title,
        String message,
        Instant createdAt,
        Instant readAt) {}
