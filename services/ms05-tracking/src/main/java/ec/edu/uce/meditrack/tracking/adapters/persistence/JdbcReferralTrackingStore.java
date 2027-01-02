package ec.edu.uce.meditrack.tracking.adapters.persistence;

import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation. Every value travels as a bind parameter, never inside the SQL text, so
 * the content of an event cannot change the query.
 */
@Repository
class JdbcReferralTrackingStore implements ReferralTrackingStore {

    private static final String COLUMNS = """
            t.referral_id, t.version, t.stage, t.waiting_since, t.origin_facility_id,
            t.destination_facility_id, t.physician_subject, t.last_event_id, t.correlation_id""";

    private final JdbcClient jdbc;

    JdbcReferralTrackingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TrackedReferral> find(UUID referralId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM referral_tracking t WHERE t.referral_id = :referralId")
                .param("referralId", referralId)
                .query(JdbcReferralTrackingStore::toReferral)
                .optional();
    }

    @Override
    public void save(TrackedReferral referral) {
        jdbc.sql("""
                        INSERT INTO referral_tracking (referral_id, version, stage, waiting_since,
                            origin_facility_id, destination_facility_id, physician_subject,
                            last_event_id, correlation_id)
                        VALUES (:referralId, :version, :stage, :waitingSince, :origin, :destination,
                            :physician, :lastEventId, :correlationId)
                        ON CONFLICT (referral_id) DO UPDATE SET
                            version = EXCLUDED.version,
                            stage = EXCLUDED.stage,
                            waiting_since = EXCLUDED.waiting_since,
                            origin_facility_id = EXCLUDED.origin_facility_id,
                            destination_facility_id = EXCLUDED.destination_facility_id,
                            physician_subject = EXCLUDED.physician_subject,
                            last_event_id = EXCLUDED.last_event_id,
                            correlation_id = EXCLUDED.correlation_id,
                            updated_at = now()""")
                .param("referralId", referral.referralId())
                .param("version", referral.version())
                .param("stage", referral.stage().name())
                .param("waitingSince", referral.waitingSince().atOffset(ZoneOffset.UTC))
                .param("origin", referral.originFacilityId())
                .param("destination", referral.destinationFacilityId())
                .param("physician", referral.physicianSubject())
                .param("lastEventId", referral.lastEventId())
                .param("correlationId", referral.correlationId())
                .update();
    }

    @Override
    public List<TrackedReferral> findOverdueWithoutAlert(Stage stage, Instant waitingBefore, int limit) {
        // The index (stage, waiting_since) finds the candidates; NOT EXISTS leaves out the alerted ones
        return jdbc.sql("SELECT " + COLUMNS + """
                         FROM referral_tracking t
                        WHERE t.stage = :stage AND t.waiting_since <= :waitingBefore
                          AND NOT EXISTS (SELECT 1 FROM deadline_alerts a
                                          WHERE a.referral_id = t.referral_id
                                            AND a.version = t.version AND a.stage = t.stage)
                        ORDER BY t.waiting_since
                        LIMIT :limit""")
                .param("stage", stage.name())
                .param("waitingBefore", waitingBefore.atOffset(ZoneOffset.UTC))
                .param("limit", limit)
                .query(JdbcReferralTrackingStore::toReferral)
                .list();
    }

    @Override
    public List<TrackedReferral> findWaitingAt(String destinationFacilityId, List<Stage> stages, int limit) {
        // The index (destination_facility_id, stage, waiting_since) answers this query
        return jdbc.sql("SELECT " + COLUMNS + """
                         FROM referral_tracking t
                        WHERE t.destination_facility_id = :destination AND t.stage IN (:stages)
                        ORDER BY t.waiting_since
                        LIMIT :limit""")
                .param("destination", destinationFacilityId)
                .param("stages", stages.stream().map(Stage::name).toList())
                .param("limit", limit)
                .query(JdbcReferralTrackingStore::toReferral)
                .list();
    }

    private static TrackedReferral toReferral(ResultSet row, int rowNumber) throws SQLException {
        return new TrackedReferral(
                row.getObject("referral_id", UUID.class),
                row.getInt("version"),
                Stage.valueOf(row.getString("stage")),
                row.getObject("waiting_since", OffsetDateTime.class).toInstant(),
                row.getString("origin_facility_id"),
                row.getString("destination_facility_id"),
                row.getString("physician_subject"),
                row.getObject("last_event_id", UUID.class),
                row.getString("correlation_id"));
    }
}
