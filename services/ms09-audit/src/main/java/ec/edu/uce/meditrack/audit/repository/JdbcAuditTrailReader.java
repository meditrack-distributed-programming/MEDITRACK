package ec.edu.uce.meditrack.audit.repository;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import ec.edu.uce.meditrack.audit.model.AuditStoreUnavailableException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of the read side. The searched value travels as a bind parameter,
 * never inside the SQL text, and each search uses its own index.
 */
@Repository
class JdbcAuditTrailReader implements AuditTrailReader {

    private static final String SELECT = "SELECT source_event_id, source_service, action, "
            + "resource_type, resource_id, actor_subject, actor_role, occurred_at, correlation_id "
            + "FROM audit_records ";
    private static final String ORDER = " ORDER BY occurred_at, id LIMIT :limit OFFSET :offset";

    private static final RowMapper<AuditRecord> RECORD = (rs, row) -> new AuditRecord(
            rs.getObject("source_event_id", UUID.class),
            rs.getString("source_service"),
            rs.getString("action"),
            rs.getString("resource_type"),
            rs.getString("resource_id"),
            rs.getString("actor_subject"),
            rs.getString("actor_role"),
            rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
            rs.getString("correlation_id"));

    private final JdbcClient jdbc;

    JdbcAuditTrailReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<AuditRecord> findByResource(String resourceId, int offset, int limit) {
        return find("WHERE resource_id = :value", resourceId, offset, limit);
    }

    @Override
    public List<AuditRecord> findByCorrelation(String correlationId, int offset, int limit) {
        return find("WHERE correlation_id = :value", correlationId, offset, limit);
    }

    private List<AuditRecord> find(String where, String value, int offset, int limit) {
        try {
            return jdbc.sql(SELECT + where + ORDER)
                    .param("value", value)
                    .param("offset", offset)
                    .param("limit", limit)
                    .query(RECORD)
                    .list();
        } catch (DataAccessException e) {
            throw new AuditStoreUnavailableException(e);
        }
    }
}
