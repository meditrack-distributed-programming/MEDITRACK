package ec.edu.uce.meditrack.tracking.adapters.persistence;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.ports.out.DeadlineAlerts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of the alerts. The unique key (referral_id, version, stage) makes an
 * alert exist once, and the booking is one UPDATE statement, so two replicas never take the same
 * pending alert at the same time.
 */
@Repository
class JdbcDeadlineAlerts implements DeadlineAlerts {

    private final JdbcClient jdbc;

    JdbcDeadlineAlerts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean add(DeadlineAlert alert) {
        int inserted = jdbc.sql("""
                        INSERT INTO deadline_alerts (event_id, referral_id, version, stage, waiting_since,
                            deadline, origin_facility_id, destination_facility_id, physician_subject,
                            correlation_id, raised_at)
                        VALUES (:eventId, :referralId, :version, :stage, :waitingSince, :deadline,
                            :origin, :destination, :physician, :correlationId, :raisedAt)
                        ON CONFLICT (referral_id, version, stage) DO NOTHING""")
                .param("eventId", alert.eventId())
                .param("referralId", alert.referralId())
                .param("version", alert.version())
                .param("stage", alert.stage().name())
                .param("waitingSince", utc(alert.waitingSince()))
                .param("deadline", utc(alert.deadline()))
                .param("origin", alert.originFacilityId())
                .param("destination", alert.destinationFacilityId())
                .param("physician", alert.physicianSubject())
                .param("correlationId", alert.correlationId())
                .param("raisedAt", utc(alert.raisedAt()))
                .update();
        return inserted == 1;
    }

    @Override
    public List<DeadlineAlert> claimPending(Instant now, Duration lease, int limit) {
        // SKIP LOCKED: a row that another replica is booking right now is left to it
        return jdbc.sql("""
                        UPDATE deadline_alerts SET claimed_until = :leaseEnd
                        WHERE event_id IN (
                            SELECT event_id FROM deadline_alerts
                            WHERE published_at IS NULL
                              AND (claimed_until IS NULL OR claimed_until < :now)
                            ORDER BY raised_at
                            LIMIT :limit
                            FOR UPDATE SKIP LOCKED)
                        RETURNING event_id, referral_id, version, stage, waiting_since, deadline,
                            origin_facility_id, destination_facility_id, physician_subject,
                            correlation_id, raised_at""")
                .param("leaseEnd", utc(now.plus(lease)))
                .param("now", utc(now))
                .param("limit", limit)
                .query(JdbcDeadlineAlerts::toAlert)
                .list();
    }

    @Override
    public void markPublished(UUID eventId, Instant publishedAt) {
        jdbc.sql("UPDATE deadline_alerts SET published_at = :at, claimed_until = NULL WHERE event_id = :eventId")
                .param("at", utc(publishedAt))
                .param("eventId", eventId)
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static DeadlineAlert toAlert(ResultSet row, int rowNumber) throws SQLException {
        return new DeadlineAlert(
                row.getObject("event_id", UUID.class),
                row.getObject("referral_id", UUID.class),
                row.getInt("version"),
                Stage.valueOf(row.getString("stage")),
                row.getObject("waiting_since", OffsetDateTime.class).toInstant(),
                row.getObject("deadline", OffsetDateTime.class).toInstant(),
                row.getString("origin_facility_id"),
                row.getString("destination_facility_id"),
                row.getString("physician_subject"),
                row.getString("correlation_id"),
                row.getObject("raised_at", OffsetDateTime.class).toInstant());
    }
}
