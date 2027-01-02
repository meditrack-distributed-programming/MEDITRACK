package ec.edu.uce.meditrack.audit.controller;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import java.time.Instant;
import java.util.UUID;

/** One entry of the trail as the API returns it (schema AuditEntry of openapi.yaml). */
record AuditEntryResponse(
        UUID eventId,
        Instant occurredAt,
        String sourceService,
        String action,
        String resourceType,
        String resourceId,
        String actorSubject,
        String actorRole,
        String correlationId) {

    static AuditEntryResponse from(AuditRecord record) {
        return new AuditEntryResponse(record.sourceEventId(), record.occurredAt(),
                record.sourceService(), record.action(), record.resourceType(), record.resourceId(),
                record.actorSubject(), record.actorRole(), record.correlationId());
    }
}
