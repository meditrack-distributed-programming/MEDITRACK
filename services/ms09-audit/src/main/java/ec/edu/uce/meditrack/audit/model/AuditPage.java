package ec.edu.uce.meditrack.audit.model;

import java.util.List;

/**
 * One page of the trail, in chronological order (oldest first): a trail reads like a story.
 *
 * @param records the entries of this page
 * @param page the number of the page, from 0
 * @param size the most entries a page holds
 * @param hasMore whether a later page has more entries
 */
public record AuditPage(List<AuditRecord> records, int page, int size, boolean hasMore) {

    public AuditPage {
        records = List.copyOf(records);
    }
}
