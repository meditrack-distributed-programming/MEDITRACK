package ec.edu.uce.meditrack.identity.domain;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * An event stored in the same transaction as the change that caused it (Transactional Outbox), and
 * delivered later. If the delivery fails, the change is not lost and the event is sent again.
 *
 * @param id identifier of the event, sent with it so that the receiver can drop repetitions
 * @param type kind of event, for example {@code PatientRegistered}
 * @param aggregateId account the event is about
 * @param data content of the event
 * @param occurredAt when the change happened
 * @param attempts deliveries already tried
 */
public record OutboxEvent(
        UUID id, String type, UUID aggregateId, Map<String, String> data, Instant occurredAt,
        int attempts) {

    public static final String PATIENT_REGISTERED = "PatientRegistered";
    public static final String PATIENT_ACTIVATED = "PatientActivated";

    public OutboxEvent {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        data = Map.copyOf(data);
    }

    public static OutboxEvent create(
            String type, UUID aggregateId, Map<String, String> data, Instant occurredAt) {
        return new OutboxEvent(UUID.randomUUID(), type, aggregateId, data, occurredAt, 0);
    }

    /** The content can hold an email address and a verification link, so it is left out. */
    @Override
    public String toString() {
        return "OutboxEvent[id=" + id + ", type=" + type + ", attempts=" + attempts + "]";
    }
}
