package ec.edu.uce.meditrack.audit.controller;

import ec.edu.uce.meditrack.audit.model.AuditPage;
import java.util.List;

/** A page of the trail as the API returns it (schema AuditPage of openapi.yaml). */
record AuditPageResponse(List<AuditEntryResponse> items, int page, int size, boolean hasMore) {

    static AuditPageResponse from(AuditPage page) {
        return new AuditPageResponse(page.records().stream().map(AuditEntryResponse::from).toList(),
                page.page(), page.size(), page.hasMore());
    }
}
