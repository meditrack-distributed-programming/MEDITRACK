package ec.edu.uce.meditrack.referrals.query;

import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The three ways to read referrals: the list of the person, a search, and one referral with its
 * timeline. The store applies the scope of the viewer; this class decides what a patient does not
 * read (the summary and the reasons) and what a referral outside the scope looks like (it does not
 * exist, so its existence is not revealed).
 */
public final class ReferralQueries {

    private final ReferralReadStore store;

    public ReferralQueries(ReferralReadStore store) {
        this.store = Objects.requireNonNull(store);
    }

    public ReferralPage list(Viewer viewer, ReferralStatus status, int page, int size) {
        return search(viewer, ReferralSearch.listing(status, page, size));
    }

    public ReferralPage search(Viewer viewer, ReferralSearch search) {
        ReferralPage found = store.search(viewer, search);
        if (viewer.seesClinicalText()) {
            return found;
        }
        List<ReferralView> items = found.items().stream().map(ReferralView::withoutSummary).toList();
        return new ReferralPage(items, found.page(), found.size(), found.totalItems());
    }

    /** @throws ReferralNotFoundException if there is none, or the viewer may not see it */
    public ReferralDetailView get(Viewer viewer, UUID id) {
        ReferralDetailView found = store.findById(viewer, id).orElseThrow(() -> new ReferralNotFoundException(id));
        if (viewer.seesClinicalText()) {
            return found;
        }
        List<HistoryEntry> history = found.history().stream()
                .map(entry -> new HistoryEntry(entry.action(), entry.fromStatus(), entry.toStatus(),
                        entry.version(), entry.actorSubject(), entry.actorRole(), entry.facilityId(),
                        null, entry.occurredAt()))
                .toList();
        return new ReferralDetailView(found.referral().withoutSummary(), history);
    }
}
