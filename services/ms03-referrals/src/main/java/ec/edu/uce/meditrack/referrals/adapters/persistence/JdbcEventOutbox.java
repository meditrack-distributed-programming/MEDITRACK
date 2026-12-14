package ec.edu.uce.meditrack.referrals.adapters.persistence;

import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueAlert;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueEventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.ReceiptOverdueEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralStoreUnavailableException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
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
class JdbcEventOutbox implements EventOutbox, OverdueEventOutbox {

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
        insert(event.eventId(), event.referral().id(), event.type().contractName(),
                event.referral().version(), event.correlationId(), message(event));
    }

    @Override
    @Transactional
    public void append(ReceiptOverdueEvent event) {
        OverdueAlert alert = event.alert();
        insert(event.eventId(), alert.referralId(), "ReceiptOverdue", alert.version(),
                event.correlationId(), message(event));
    }

    private void insert(UUID id, UUID aggregate, String type, int version, String correlation,
            Map<String, Object> message) {
        try {
            jdbc.sql("INSERT INTO outbox_events (id, aggregate_id, event_type, version, "
                            + "correlation_id, payload) "
                            + "VALUES (:id, :aggregate, :type, :version, :correlation, :payload::jsonb)")
                    .param("id", id)
                    .param("aggregate", aggregate)
                    .param("type", type)
                    .param("version", version)
                    .param("correlation", correlation)
                    .param("payload", json.writeValueAsString(message))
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

        return envelope(event.eventId(), event.type().contractName(), referral.id(), referral.version(),
                event.occurredAt(), event.correlationId(), payload);
    }

    /** The alert has its own fields, and no patient data, no summary and no free text. */
    private static Map<String, Object> message(ReceiptOverdueEvent event) {
        OverdueAlert alert = event.alert();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("referral_id", alert.referralId().toString());
        payload.put("version", alert.version());
        payload.put("origin_facility_id", alert.originFacilityId());
        payload.put("destination_facility_id", alert.destinationFacilityId());
        payload.put("physician_subject", alert.physicianSubject());
        payload.put("receipt_deadline", alert.receiptDeadline().toString());
        payload.put("hours_overdue", alert.hoursOverdue());
        return envelope(event.eventId(), "ReceiptOverdue", alert.referralId(), alert.version(),
                event.occurredAt(), event.correlationId(), payload);
    }

    private static Map<String, Object> envelope(UUID eventId, String type, UUID aggregate, int version,
            Instant occurredAt, String correlationId, Map<String, Object> payload) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("event_id", eventId.toString());
        envelope.put("event_type", type);
        envelope.put("aggregate_id", aggregate.toString());
        envelope.put("version", version);
        envelope.put("timestamp_utc", occurredAt.toString());
        envelope.put("correlation_id", correlationId);
        envelope.put("schema_version", SCHEMA_VERSION);
        envelope.put("payload", payload);
        return envelope;
    }
}
