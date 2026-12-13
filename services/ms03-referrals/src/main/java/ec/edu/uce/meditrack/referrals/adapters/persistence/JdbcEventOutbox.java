package ec.edu.uce.meditrack.referrals.adapters.persistence;

import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralStoreUnavailableException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores each event in the table {@code outbox_events}, in the transaction that is already open, so
 * the event exists if and only if the change that caused it was committed. The message is written
 * as the contract of {@code events/} describes it; a relay publishes it to Kafka later.
 */
@Repository
class JdbcEventOutbox implements EventOutbox {

    private static final String SCHEMA_VERSION = "1";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcEventOutbox(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    @Transactional
    public void append(ReferralEvent event) {
        try {
            jdbc.sql("INSERT INTO outbox_events (id, aggregate_id, event_type, version, "
                            + "correlation_id, payload) "
                            + "VALUES (:id, :aggregate, :type, :version, :correlation, :payload::jsonb)")
                    .param("id", event.eventId())
                    .param("aggregate", event.referral().id())
                    .param("type", event.type().contractName())
                    .param("version", event.referral().version())
                    .param("correlation", event.correlationId())
                    .param("payload", json.writeValueAsString(message(event)))
                    .update();
        } catch (DataIntegrityViolationException e) {
            // A rule of the schema was broken: a bug of the caller, not an unavailable database
            throw e;
        } catch (DataAccessException e) {
            throw new ReferralStoreUnavailableException(e);
        }
    }

    /** The envelope and the state of the referral, with the names of the JSON Schemas. */
    private static Map<String, Object> message(ReferralEvent event) {
        Referral referral = event.referral();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("referral_id", referral.id().toString());
        payload.put("patient_id", referral.patientId().value());
        payload.put("origin_facility_id", referral.originFacilityId().value());
        payload.put("destination_facility_id", referral.destinationFacilityId().value());
        payload.put("referral_type", referral.referralType().name());
        referral.authorization().ifPresent(code -> payload.put("authorization_code", code.value()));
        payload.put("status", referral.status().name());
        payload.put("version", referral.version());
        payload.put("physician_subject", referral.physicianSubject());
        payload.put("summary", referral.summary());
        payload.put("submitted_at", referral.submittedAt().toString());
        payload.put("receipt_deadline", referral.receiptDeadline().toString());
        payload.put("actor_subject", event.actor().subject());
        payload.put("actor_role", event.actor().role().name());
        if (event.reason() != null) {
            payload.put("reason", event.reason());
        }

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("event_id", event.eventId().toString());
        envelope.put("event_type", event.type().contractName());
        envelope.put("aggregate_id", referral.id().toString());
        envelope.put("version", referral.version());
        envelope.put("timestamp_utc", event.occurredAt().toString());
        envelope.put("correlation_id", event.correlationId());
        envelope.put("schema_version", SCHEMA_VERSION);
        envelope.put("payload", payload);
        return envelope;
    }
}
