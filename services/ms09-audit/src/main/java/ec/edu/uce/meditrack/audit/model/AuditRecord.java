package ec.edu.uce.meditrack.audit.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One entry of the audit trail: who did what, to which resource and when. It holds only the fields
 * of the event envelope and the actor, never the payload of the event, so no clinical data reaches
 * the trail.
 *
 * @param sourceEventId the event id of the envelope; the same event is recorded once
 * @param sourceService the service that published the event, for example {@code ms03}
 * @param action the event type in upper case, for example {@code REFERRAL_SUBMITTED}
 * @param resourceType what the event is about, for example {@code referral}
 * @param resourceId the id of that resource (the aggregate id of the envelope)
 * @param actorSubject the subject of the token of the person who acted, or {@link #SYSTEM_ACTOR}
 * @param actorRole the role the person acted with, or {@link #SYSTEM_ROLE}
 * @param occurredAt when it happened in the source service
 * @param correlationId the id of the request that caused it, if the event carries one
 */
public record AuditRecord(
        UUID sourceEventId,
        String sourceService,
        String action,
        String resourceType,
        String resourceId,
        String actorSubject,
        String actorRole,
        Instant occurredAt,
        String correlationId) {

    /** The actor of an event that no person caused, such as an overdue alert. */
    public static final String SYSTEM_ACTOR = "system";

    public static final String SYSTEM_ROLE = "SYSTEM";

    public AuditRecord {
        Objects.requireNonNull(sourceEventId, "sourceEventId");
        Objects.requireNonNull(sourceService, "sourceService");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(resourceType, "resourceType");
        Objects.requireNonNull(resourceId, "resourceId");
        Objects.requireNonNull(actorSubject, "actorSubject");
        Objects.requireNonNull(actorRole, "actorRole");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }
}
