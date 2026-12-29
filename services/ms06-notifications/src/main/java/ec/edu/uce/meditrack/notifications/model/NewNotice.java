package ec.edu.uce.meditrack.notifications.model;

/**
 * A notice that an automation asks to create, before it has an identifier.
 *
 * @param recipientId subject of the access token of the person who receives it
 * @param type kind of notice, for example {@code WELCOME}
 * @param title short text shown in the list
 * @param message full text
 */
public record NewNotice(String recipientId, String type, String title, String message) {}
