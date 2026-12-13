package ec.edu.uce.meditrack.referrals.adapters.persistence;

import ec.edu.uce.meditrack.referrals.ports.out.OutboxRelayStore;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralStoreUnavailableException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The events of the table {@code outbox_events} that wait to be published. It joins the transaction
 * that the relay opens for each round.
 */
@Repository
class JdbcOutboxRelayStore implements OutboxRelayStore {

    /** Any number works if every task of MS-03 uses the same one. */
    private static final long RELAY_LOCK = 4_300_001L;
    private static final int MAX_REASON = 300;

    private final JdbcClient jdbc;

    JdbcOutboxRelayStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The lock of PostgreSQL is released by itself when the transaction of the round ends. */
    @Override
    public boolean claimRound() {
        return run(() -> jdbc.sql("SELECT pg_try_advisory_xact_lock(:key)")
                .param("key", RELAY_LOCK)
                .query(Boolean.class)
                .single());
    }

    /** Only the oldest pending event of each referral is offered: a later one never overtakes it. */
    @Override
    public List<PendingEvent> findDue(Instant now, int limit) {
        return run(() -> jdbc.sql("""
                        SELECT e.id, e.aggregate_id, e.event_type, e.payload::text AS payload, e.attempts
                        FROM outbox_events e
                        WHERE e.published_at IS NULL AND e.given_up_at IS NULL
                          AND e.next_attempt_at <= :now
                          AND NOT EXISTS (
                              SELECT 1 FROM outbox_events earlier
                              WHERE earlier.aggregate_id = e.aggregate_id
                                AND earlier.sequence_no < e.sequence_no
                                AND earlier.published_at IS NULL AND earlier.given_up_at IS NULL)
                        ORDER BY e.sequence_no
                        LIMIT :limit
                        """)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .param("limit", limit)
                .query((row, number) -> new PendingEvent(
                        row.getObject("id", UUID.class),
                        row.getObject("aggregate_id", UUID.class),
                        row.getString("event_type"),
                        row.getString("payload"),
                        row.getInt("attempts")))
                .list());
    }

    @Override
    public void markPublished(UUID eventId, Instant publishedAt) {
        run(() -> jdbc.sql("UPDATE outbox_events SET published_at = :at, last_error = NULL WHERE id = :id")
                .param("at", publishedAt.atOffset(ZoneOffset.UTC))
                .param("id", eventId)
                .update());
    }

    @Override
    public void markFailed(
            UUID eventId, int attempts, Instant nextAttemptAt, boolean giveUp, String reason) {
        String shortReason = reason == null ? null : reason.substring(0, Math.min(reason.length(), MAX_REASON));
        run(() -> jdbc.sql("""
                        UPDATE outbox_events
                        SET attempts = :attempts, next_attempt_at = :next, last_error = :reason,
                            given_up_at = CASE WHEN :giveUp THEN now() END
                        WHERE id = :id
                        """)
                .param("attempts", attempts)
                .param("next", nextAttemptAt.atOffset(ZoneOffset.UTC))
                .param("reason", shortReason)
                .param("giveUp", giveUp)
                .param("id", eventId)
                .update());
    }

    private static <T> T run(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException e) {
            throw new ReferralStoreUnavailableException(e);
        }
    }
}
