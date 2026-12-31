package ec.edu.uce.meditrack.audit.repository;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation. Every value travels as a bind parameter, never inside the SQL text, so
 * the content of an event cannot change the query.
 */
@Repository
class JdbcAuditRecordRepository implements AuditRecordRepository {

    private final JdbcClient jdbc;

    JdbcAuditRecordRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean append(AuditRecord record) {
        // An event that was already recorded (read again after a restart) inserts nothing
        int inserted = jdbc.sql("""
                        INSERT INTO audit_records (source_event_id, source_service, action,
                            resource_type, resource_id, actor_subject, actor_role, occurred_at,
                            correlation_id)
                        VALUES (:sourceEventId, :sourceService, :action, :resourceType,
                            :resourceId, :actorSubject, :actorRole, :occurredAt, :correlationId)
                        ON CONFLICT (source_event_id) DO NOTHING""")
                .param("sourceEventId", record.sourceEventId())
                .param("sourceService", record.sourceService())
                .param("action", record.action())
                .param("resourceType", record.resourceType())
                .param("resourceId", record.resourceId())
                .param("actorSubject", record.actorSubject())
                .param("actorRole", record.actorRole())
                .param("occurredAt", record.occurredAt().atOffset(ZoneOffset.UTC))
                .param("correlationId", record.correlationId())
                .update();
        return inserted == 1;
    }
}
