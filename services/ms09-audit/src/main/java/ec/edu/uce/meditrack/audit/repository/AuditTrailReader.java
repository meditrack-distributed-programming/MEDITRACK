package ec.edu.uce.meditrack.audit.repository;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import java.util.List;

/**
 * The read side of the trail, kept apart from the writer (CQRS): it only reads, in chronological
 * order (the time of the event, then the order in which it was recorded).
 */
public interface AuditTrailReader {

    /** The entries about one resource, for example every event of a referral. */
    List<AuditRecord> findByResource(String resourceId, int offset, int limit);

    /** The entries caused by one request, followed across the services by its correlation id. */
    List<AuditRecord> findByCorrelation(String correlationId, int offset, int limit);
}
