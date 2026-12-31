package ec.edu.uce.meditrack.audit.consumer;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a message of a topic with the envelope of the MediTrack events (see
 * {@code services/ms03-referrals/events/envelope.schema.json}) and turns it into an audit record.
 *
 * <p>Only the envelope and the actor of the payload are read: {@code actor_subject} and
 * {@code actor_role}. The rest of the payload (summary, reason, patient id) is ignored, so no clinical
 * data reaches the trail. An event without an actor, such as the overdue alert, was caused by the
 * system. It does not depend on the event types of one service, so a new type is audited without a
 * change here.
 */
final class AuditEventParser {

    // The longest values that fit in the columns of the table
    private static final int ID_LENGTH = 64;
    private static final int SUBJECT_LENGTH = 128;
    private static final Pattern EVENT_TYPE = Pattern.compile("[A-Z][A-Za-z0-9]{0,47}");

    private final JsonMapper json;

    AuditEventParser(JsonMapper json) {
        this.json = json;
    }

    /**
     * @throws RuntimeException if the message is not valid JSON or lacks a field of the envelope
     */
    AuditRecord parse(String message, AuditConsumerProperties.Source source) {
        JsonNode envelope = json.readTree(message);
        String eventType = text(envelope, "event_type", ID_LENGTH);
        if (!EVENT_TYPE.matcher(eventType).matches()) {
            throw new IllegalArgumentException("event_type is not a name of an event");
        }
        JsonNode payload = envelope.path("payload");
        boolean causedByAPerson = payload.hasNonNull("actor_subject");
        return new AuditRecord(
                UUID.fromString(text(envelope, "event_id", ID_LENGTH)),
                source.service(),
                action(eventType),
                source.resourceType(),
                text(envelope, "aggregate_id", ID_LENGTH),
                causedByAPerson ? text(payload, "actor_subject", SUBJECT_LENGTH) : AuditRecord.SYSTEM_ACTOR,
                causedByAPerson ? text(payload, "actor_role", ID_LENGTH) : AuditRecord.SYSTEM_ROLE,
                Instant.parse(text(envelope, "timestamp_utc", ID_LENGTH)),
                envelope.hasNonNull("correlation_id") ? text(envelope, "correlation_id", ID_LENGTH) : null);
    }

    /** ReferralSubmitted becomes REFERRAL_SUBMITTED. */
    static String action(String eventType) {
        return eventType.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }

    private static String text(JsonNode node, String field, int maxLength) {
        JsonNode value = node.get(field);
        if (value == null || !value.isString() || value.asString().isBlank()
                || value.asString().length() > maxLength) {
            throw new IllegalArgumentException(field + " is missing or too long");
        }
        return value.asString();
    }
}
