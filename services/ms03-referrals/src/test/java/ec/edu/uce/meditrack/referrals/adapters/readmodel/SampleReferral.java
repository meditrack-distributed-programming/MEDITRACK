package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** Writes the messages of a referral as the contract of {@code events/} describes them. */
record SampleReferral(UUID id, String patient, String origin, String destination, String physician, String summary) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    static SampleReferral of(String patient, String origin, String destination, String physician, String summary) {
        return new SampleReferral(UUID.randomUUID(), patient, origin, destination, physician, summary);
    }

    String submitted(Instant at) {
        return submitted(UUID.randomUUID(), at);
    }

    String submitted(UUID eventId, Instant at) {
        return message(eventId, "ReferralSubmitted", "SUBMITTED", 1, "ORIGINATING_PHYSICIAN", physician, null, at);
    }

    String received(Instant at) {
        return message(UUID.randomUUID(), "ReferralReceived", "RECEIVED", 1, "RECEIVING_COORDINATOR", "sub-receiver", null, at);
    }

    String returned(Instant at, String reason) {
        return message(UUID.randomUUID(), "ReferralReturned", "RETURNED", 1, "RECEIVING_COORDINATOR", "sub-receiver", reason, at);
    }

    private String message(UUID eventId, String type, String status, int version, String role, String actor,
            String reason, Instant at) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("referral_id", id.toString());
        payload.put("patient_id", patient);
        payload.put("origin_facility_id", origin);
        payload.put("destination_facility_id", destination);
        payload.put("referral_type", "INTERNAL");
        payload.put("status", status);
        payload.put("version", version);
        payload.put("physician_subject", physician);
        payload.put("summary", summary);
        payload.put("submitted_at", at.toString());
        payload.put("receipt_deadline", at.plusSeconds(86_400).toString());
        payload.put("actor_subject", actor);
        payload.put("actor_role", role);
        if (reason != null) {
            payload.put("reason", reason);
        }
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("event_id", eventId.toString());
        envelope.put("event_type", type);
        envelope.put("aggregate_id", id.toString());
        envelope.put("version", version);
        envelope.put("timestamp_utc", at.toString());
        envelope.put("correlation_id", "test");
        envelope.put("schema_version", "1");
        envelope.put("payload", payload);
        return JSON.writeValueAsString(envelope);
    }
}
