package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.query.ReferralChange;
import ec.edu.uce.meditrack.referrals.query.ReferralView;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a message of the topic as the contract of {@code events/} describes it and says what it
 * changes in the read model. The six events that change a referral carry its whole state, so nothing
 * else is asked. Any other event type (the overdue alert, a type of a later version) changes
 * nothing here and is skipped.
 */
final class ReferralEventParser {

    private final JsonMapper json;

    ReferralEventParser(JsonMapper json) {
        this.json = json;
    }

    /**
     * @return the change, or empty when the event is not one that changes a referral
     * @throws RuntimeException if the message is not valid JSON or lacks a field of the contract
     */
    Optional<ReferralChange> parse(String message) {
        JsonNode envelope = json.readTree(message);
        Kind kind = Kind.of(envelope.get("event_type").asString());
        if (kind == null) {
            return Optional.empty();
        }
        JsonNode p = envelope.get("payload");
        Instant occurredAt = Instant.parse(envelope.get("timestamp_utc").asString());
        ReferralStatus status = ReferralStatus.valueOf(text(p, "status"));
        int version = p.get("version").asInt();
        ActorRole actorRole = ActorRole.valueOf(text(p, "actor_role"));
        // The receiving coordinator acts for the destination; every other actor for the origin
        String actorFacility = actorRole == ActorRole.RECEIVING_COORDINATOR
                ? text(p, "destination_facility_id") : text(p, "origin_facility_id");

        ReferralView state = new ReferralView(
                UUID.fromString(text(p, "referral_id")),
                text(p, "patient_id"),
                text(p, "origin_facility_id"),
                text(p, "destination_facility_id"),
                ReferralType.valueOf(text(p, "referral_type")),
                p.hasNonNull("authorization_code") ? text(p, "authorization_code") : null,
                text(p, "summary"),
                status,
                version,
                text(p, "physician_subject"),
                Instant.parse(text(p, "submitted_at")),
                occurredAt,
                Instant.parse(text(p, "receipt_deadline")));
        HistoryEntry entry = new HistoryEntry(
                kind.action, kind.from, status, version, text(p, "actor_subject"), actorRole,
                new FacilityId(actorFacility), p.hasNonNull("reason") ? text(p, "reason") : null,
                occurredAt);
        return Optional.of(new ReferralChange(UUID.fromString(envelope.get("event_id").asString()), state, entry));
    }

    private static String text(JsonNode node, String field) {
        return node.get(field).asString();
    }

    /** The events that change a referral, with the action they write and the status it comes from. */
    private enum Kind {
        SUBMITTED("ReferralSubmitted", HistoryAction.SUBMITTED, null),
        RECEIVED("ReferralReceived", HistoryAction.RECEIVED, ReferralStatus.SUBMITTED),
        ACCEPTED("ReferralAccepted", HistoryAction.ACCEPTED, ReferralStatus.RECEIVED),
        RETURNED("ReferralReturned", HistoryAction.RETURNED, ReferralStatus.RECEIVED),
        RESUBMITTED("ReferralResubmitted", HistoryAction.RESUBMITTED, ReferralStatus.RETURNED),
        CLOSED("ReferralClosed", HistoryAction.CLOSED, ReferralStatus.ACCEPTED);

        private final String contractName;
        private final HistoryAction action;
        private final ReferralStatus from;

        Kind(String contractName, HistoryAction action, ReferralStatus from) {
            this.contractName = contractName;
            this.action = action;
            this.from = from;
        }

        static Kind of(String contractName) {
            for (Kind kind : values()) {
                if (kind.contractName.equals(contractName)) {
                    return kind;
                }
            }
            return null;
        }
    }
}
