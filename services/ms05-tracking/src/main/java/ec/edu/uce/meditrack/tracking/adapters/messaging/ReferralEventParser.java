package ec.edu.uce.meditrack.tracking.adapters.messaging;

import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a message of the topic as the contract of {@code services/ms03-referrals/events/} describes
 * it. The six events that change a referral carry its whole state; only the fields MS-05 needs are
 * read (id, version, status, facilities, physician), never the summary, the reason or the patient
 * id. Any other event type (the overdue alert, a type of a later version) changes no stage and is
 * skipped.
 */
final class ReferralEventParser {

    private static final Set<String> STAGE_CHANGES = Set.of("ReferralSubmitted", "ReferralReceived",
            "ReferralAccepted", "ReferralReturned", "ReferralResubmitted", "ReferralClosed");
    // The longest values that fit in the columns of the table
    private static final int ID_LENGTH = 64;
    private static final int FACILITY_LENGTH = 40;
    private static final int SUBJECT_LENGTH = 128;

    private final JsonMapper json;

    ReferralEventParser(JsonMapper json) {
        this.json = json;
    }

    /**
     * @return the state the event reports, or empty when the event changes no stage
     * @throws RuntimeException if the message is not valid JSON or lacks a field of the contract
     */
    Optional<TrackedReferral> parse(String message) {
        JsonNode envelope = json.readTree(message);
        if (!STAGE_CHANGES.contains(text(envelope, "event_type", ID_LENGTH))) {
            return Optional.empty();
        }
        JsonNode payload = envelope.path("payload");
        return Optional.of(new TrackedReferral(
                UUID.fromString(text(payload, "referral_id", ID_LENGTH)),
                payload.path("version").asInt(0),
                Stage.valueOf(text(payload, "status", ID_LENGTH)),
                // The stage starts when MS-03 recorded the event
                Instant.parse(text(envelope, "timestamp_utc", ID_LENGTH)),
                text(payload, "origin_facility_id", FACILITY_LENGTH),
                text(payload, "destination_facility_id", FACILITY_LENGTH),
                text(payload, "physician_subject", SUBJECT_LENGTH),
                UUID.fromString(text(envelope, "event_id", ID_LENGTH)),
                envelope.hasNonNull("correlation_id") ? text(envelope, "correlation_id", ID_LENGTH) : null));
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
