package ec.edu.uce.meditrack.referrals.adapters.persistence;

import ec.edu.uce.meditrack.referrals.ports.out.OverdueAlert;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueAlerts;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralStoreUnavailableException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Raises the alerts with one statement. The primary key of {@code overdue_alerts} (referral and
 * version) makes the insert skip a referral that already has its alert, and only the rows that were
 * really inserted come back, so two instances running together raise each alert once.
 */
@Repository
class JdbcOverdueAlerts implements OverdueAlerts {

    private final JdbcClient jdbc;

    JdbcOverdueAlerts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<OverdueAlert> raiseDue(Instant now, Duration window) {
        try {
            return jdbc.sql("""
                            WITH due AS (
                                SELECT id, version, origin_facility_id, destination_facility_id,
                                       physician_subject,
                                       submitted_at + make_interval(secs => :windowSeconds) AS deadline
                                FROM referrals
                                WHERE status = 'SUBMITTED'
                                  AND submitted_at + make_interval(secs => :windowSeconds) <= :now
                            ),
                            raised AS (
                                INSERT INTO overdue_alerts (referral_id, version, receipt_deadline, hours_overdue)
                                SELECT id, version, deadline,
                                       CAST(floor(extract(epoch FROM (:now - deadline)) / 3600) AS integer)
                                FROM due
                                ON CONFLICT (referral_id, version) DO NOTHING
                                RETURNING referral_id, version, receipt_deadline, hours_overdue
                            )
                            SELECT r.referral_id, r.version, due.origin_facility_id,
                                   due.destination_facility_id, due.physician_subject,
                                   r.receipt_deadline, r.hours_overdue
                            FROM raised r
                            JOIN due ON due.id = r.referral_id
                            ORDER BY r.receipt_deadline
                            """)
                    .param("windowSeconds", (double) window.toSeconds())
                    .param("now", now.atOffset(ZoneOffset.UTC))
                    .query((row, number) -> new OverdueAlert(
                            row.getObject("referral_id", UUID.class),
                            row.getInt("version"),
                            row.getString("origin_facility_id"),
                            row.getString("destination_facility_id"),
                            row.getString("physician_subject"),
                            row.getObject("receipt_deadline", OffsetDateTime.class).toInstant(),
                            row.getInt("hours_overdue")))
                    .list();
        } catch (DataAccessException e) {
            throw new ReferralStoreUnavailableException(e);
        }
    }
}
