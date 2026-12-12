package ec.edu.uce.meditrack.referrals.adapters.persistence;

import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.AuthorizationCode;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import ec.edu.uce.meditrack.referrals.domain.PatientId;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralConflictException;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralStoreUnavailableException;
import ec.edu.uce.meditrack.referrals.ports.out.StoredReferral;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL implementation. Every value travels as a bind parameter, never inside the SQL text.
 *
 * <p>The row of a referral and its history entries are written in one transaction. The row carries a
 * lock version: an update says which version it read, and if another transaction saved first the
 * update finds no row and the call fails with {@link ReferralConflictException}. The history is only
 * appended: the database refuses to change or delete an entry.
 */
@Repository
class JdbcReferralRepository implements ReferralRepository {

    private static final String REFERRAL_COLUMNS = "id, patient_id, origin_facility_id, "
            + "destination_facility_id, referral_type, authorization_code, summary, status, version, "
            + "physician_subject, submitted_at, updated_at, lock_version";

    private final JdbcClient jdbc;

    JdbcReferralRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void add(Referral referral) {
        try {
            jdbc.sql("INSERT INTO referrals (id, patient_id, origin_facility_id, "
                            + "destination_facility_id, referral_type, authorization_code, summary, "
                            + "status, version, physician_subject, submitted_at, updated_at) "
                            + "VALUES (:id, :patientId, :origin, :destination, :type, :code, :summary, "
                            + ":status, :version, :physician, :submittedAt, :updatedAt)")
                    .param("id", referral.id())
                    .param("patientId", referral.patientId().value())
                    .param("origin", referral.originFacilityId().value())
                    .param("destination", referral.destinationFacilityId().value())
                    .param("type", referral.referralType().name())
                    .param("code", code(referral))
                    .param("summary", referral.summary())
                    .param("status", referral.status().name())
                    .param("version", referral.version())
                    .param("physician", referral.physicianSubject())
                    .param("submittedAt", utc(referral.submittedAt()))
                    .param("updatedAt", utc(referral.updatedAt()))
                    .update();
            appendHistory(referral, 0);
        } catch (DuplicateKeyException e) {
            throw new ReferralConflictException("The referral already exists");
        } catch (DataIntegrityViolationException e) {
            // A rule of the schema was broken: a bug of the caller, not an unavailable database
            throw e;
        } catch (DataAccessException e) {
            throw new ReferralStoreUnavailableException(e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredReferral> findById(UUID id) {
        try {
            Optional<Row> row = jdbc.sql(
                            "SELECT " + REFERRAL_COLUMNS + " FROM referrals WHERE id = :id")
                    .param("id", id)
                    .query((rs, n) -> Row.of(rs))
                    .optional();
            if (row.isEmpty()) {
                return Optional.empty();
            }
            List<HistoryEntry> history = jdbc.sql("SELECT action, from_status, to_status, version, "
                            + "actor_subject, actor_role, facility_id, reason, occurred_at "
                            + "FROM referral_history WHERE referral_id = :id ORDER BY seq")
                    .param("id", id)
                    .query((rs, n) -> history(rs))
                    .list();
            return Optional.of(new StoredReferral(row.get().toReferral(history), row.get().lock));
        } catch (DataAccessException e) {
            throw new ReferralStoreUnavailableException(e);
        }
    }

    @Override
    @Transactional
    public void update(Referral changed, long readLockVersion) {
        try {
            int rows = jdbc.sql("UPDATE referrals SET destination_facility_id = :destination, "
                            + "referral_type = :type, authorization_code = :code, summary = :summary, "
                            + "status = :status, version = :version, submitted_at = :submittedAt, "
                            + "updated_at = :updatedAt, lock_version = lock_version + 1 "
                            + "WHERE id = :id AND lock_version = :lock")
                    .param("destination", changed.destinationFacilityId().value())
                    .param("type", changed.referralType().name())
                    .param("code", code(changed))
                    .param("summary", changed.summary())
                    .param("status", changed.status().name())
                    .param("version", changed.version())
                    .param("submittedAt", utc(changed.submittedAt()))
                    .param("updatedAt", utc(changed.updatedAt()))
                    .param("id", changed.id())
                    .param("lock", readLockVersion)
                    .update();
            if (rows == 0) {
                throw new ReferralConflictException("The referral was changed by somebody else");
            }
            int stored = jdbc.sql("SELECT count(*) FROM referral_history WHERE referral_id = :id")
                    .param("id", changed.id())
                    .query(Integer.class)
                    .single();
            if (changed.history().size() < stored) {
                throw new ReferralConflictException("The history cannot lose entries");
            }
            appendHistory(changed, stored);
        } catch (DataIntegrityViolationException e) {
            // A rule of the schema was broken: a bug of the caller, not an unavailable database
            throw e;
        } catch (DataAccessException e) {
            throw new ReferralStoreUnavailableException(e);
        }
    }

    /** Writes the entries from position {@code from} on; the earlier ones are already stored. */
    private void appendHistory(Referral referral, int from) {
        List<HistoryEntry> entries = referral.history();
        for (int seq = from; seq < entries.size(); seq++) {
            HistoryEntry entry = entries.get(seq);
            jdbc.sql("INSERT INTO referral_history (referral_id, seq, action, from_status, to_status, "
                            + "version, actor_subject, actor_role, facility_id, reason, occurred_at) "
                            + "VALUES (:id, :seq, :action, :from, :to, :version, :subject, :role, "
                            + ":facility, :reason, :occurredAt)")
                    .param("id", referral.id())
                    .param("seq", seq)
                    .param("action", entry.action().name())
                    .param("from", entry.fromStatus() == null ? null : entry.fromStatus().name())
                    .param("to", entry.toStatus().name())
                    .param("version", entry.version())
                    .param("subject", entry.actorSubject())
                    .param("role", entry.actorRole().name())
                    .param("facility", entry.facilityId().value())
                    .param("reason", entry.reason())
                    .param("occurredAt", utc(entry.occurredAt()))
                    .update();
        }
    }

    private static String code(Referral referral) {
        return referral.authorizationCode() == null ? null : referral.authorizationCode().value();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static HistoryEntry history(ResultSet rs) throws SQLException {
        String from = rs.getString("from_status");
        return new HistoryEntry(
                HistoryAction.valueOf(rs.getString("action")),
                from == null ? null : ReferralStatus.valueOf(from),
                ReferralStatus.valueOf(rs.getString("to_status")),
                rs.getInt("version"),
                rs.getString("actor_subject"),
                ActorRole.valueOf(rs.getString("actor_role")),
                new FacilityId(rs.getString("facility_id")),
                rs.getString("reason"),
                instant(rs, "occurred_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    /** The columns of a referral row, before its history is joined to it. */
    private record Row(UUID id, String patientId, String origin, String destination, String type,
            String code, String summary, String status, int version, String physician,
            Instant submittedAt, Instant updatedAt, long lock) {

        static Row of(ResultSet rs) throws SQLException {
            return new Row(
                    rs.getObject("id", UUID.class),
                    rs.getString("patient_id"),
                    rs.getString("origin_facility_id"),
                    rs.getString("destination_facility_id"),
                    rs.getString("referral_type"),
                    rs.getString("authorization_code"),
                    rs.getString("summary"),
                    rs.getString("status"),
                    rs.getInt("version"),
                    rs.getString("physician_subject"),
                    instant(rs, "submitted_at"),
                    instant(rs, "updated_at"),
                    rs.getLong("lock_version"));
        }

        Referral toReferral(List<HistoryEntry> history) {
            return new Referral(id, new PatientId(patientId), new FacilityId(origin),
                    new FacilityId(destination), ReferralType.valueOf(type),
                    code == null ? null : new AuthorizationCode(code), summary,
                    ReferralStatus.valueOf(status), version, physician, submittedAt, updatedAt,
                    history);
        }
    }
}
