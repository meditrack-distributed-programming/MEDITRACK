package ec.edu.uce.meditrack.audit.service;

import ec.edu.uce.meditrack.audit.model.AuditPage;
import ec.edu.uce.meditrack.audit.model.AuditRecord;
import ec.edu.uce.meditrack.audit.repository.AuditTrailReader;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Reads the trail page by page, oldest first. It never changes it: the read side and the write side
 * (AuditTrailService) are separate.
 */
@Service
public class AuditQueryService {

    private final AuditTrailReader reader;

    AuditQueryService(AuditTrailReader reader) {
        this.reader = reader;
    }

    /** Every entry about one resource, such as the whole story of a referral. */
    public AuditPage trailOfResource(String resourceId, int page, int size) {
        // One entry more than the page tells whether a later page exists, without counting
        return pageOf(reader.findByResource(resourceId, page * size, size + 1), page, size);
    }

    /** Every entry caused by one request, across the services. */
    public AuditPage trailOfRequest(String correlationId, int page, int size) {
        return pageOf(reader.findByCorrelation(correlationId, page * size, size + 1), page, size);
    }

    private static AuditPage pageOf(List<AuditRecord> found, int page, int size) {
        boolean hasMore = found.size() > size;
        return new AuditPage(hasMore ? found.subList(0, size) : found, page, size, hasMore);
    }
}
