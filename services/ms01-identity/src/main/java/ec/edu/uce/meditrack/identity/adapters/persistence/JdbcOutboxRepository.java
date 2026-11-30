package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.ports.out.OutboxPort;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The outbox table. The relay of one MS-01 instance reads it; with several instances the query would
 * need {@code FOR UPDATE SKIP LOCKED} inside the delivery transaction.
 */
class JdbcOutboxRepository implements OutboxPort {

    private static final TypeReference<Map<String, String>> DATA = new TypeReference<>() {};
    // Only needed to send the email: erased once the event is delivered
    private static final String DELIVERY_ONLY = "verification_url";
    private static final int MAX_REASON = 200;

    private final JdbcClient database;
    private final JsonMapper json;

    JdbcOutboxRepository(JdbcClient database, JsonMapper json) {
        this.database = database;
        this.json = json;
    }

    /** Called inside the transaction of the change that produced the event. */
    void insert(OutboxEvent event) {
        database.sql("""
                        INSERT INTO outbox_events
                            (id, event_type, aggregate_id, payload, created_at, next_attempt_at)
                        VALUES (?, ?, ?, ?::jsonb, ?, ?)
                        """)
                .params(event.id(), event.type(), event.aggregateId(),
                        json.writeValueAsString(event.data()),
                        Timestamp.from(event.occurredAt()), Timestamp.from(event.occurredAt()))
                .update();
    }

    @Override
    public List<OutboxEvent> findDue(Instant now, int limit) {
        return run(() -> database.sql("""
                        SELECT id, event_type, aggregate_id, payload::text AS payload, created_at,
                               attempts
                        FROM outbox_events
                        WHERE status = 'PENDING' AND next_attempt_at <= ?
                        ORDER BY created_at
                        LIMIT ?
                        """)
                .params(Timestamp.from(now), limit)
                .query((row, number) -> new OutboxEvent(
                        row.getObject("id", UUID.class),
                        row.getString("event_type"),
                        row.getObject("aggregate_id", UUID.class),
                        json.readValue(row.getString("payload"), DATA),
                        row.getTimestamp("created_at").toInstant(),
                        row.getInt("attempts")))
                .list());
    }

    @Override
    public void markDelivered(UUID eventId, Instant deliveredAt) {
        run(() -> database.sql("""
                        UPDATE outbox_events
                        SET status = 'PUBLISHED', published_at = ?, last_error = NULL,
                            payload = payload - ?
                        WHERE id = ?
                        """)
                .params(Timestamp.from(deliveredAt), DELIVERY_ONLY, eventId)
                .update());
    }

    @Override
    public void markFailed(
            UUID eventId, int attempts, Instant nextAttemptAt, boolean giveUp, String reason) {
        String shortReason = reason == null
                ? null
                : reason.substring(0, Math.min(reason.length(), MAX_REASON));
        run(() -> database.sql("""
                        UPDATE outbox_events
                        SET attempts = ?, next_attempt_at = ?, last_error = ?, status = ?
                        WHERE id = ?
                        """)
                .params(attempts, Timestamp.from(nextAttemptAt), shortReason,
                        giveUp ? "FAILED" : "PENDING", eventId)
                .update());
    }

    private static <T> T run(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException e) {
            throw new AccountStoreUnavailableException(e);
        }
    }
}
