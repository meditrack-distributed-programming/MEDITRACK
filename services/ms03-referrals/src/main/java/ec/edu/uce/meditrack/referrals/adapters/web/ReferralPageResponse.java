package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.query.ReferralPage;
import java.util.List;

/** One page of referrals (schema ReferralPage of openapi.yaml). */
record ReferralPageResponse(List<ReferralResponse> items, int page, int size, long totalItems) {

    static ReferralPageResponse from(ReferralPage page) {
        return new ReferralPageResponse(
                page.items().stream().map(ReferralResponse::from).toList(),
                page.page(), page.size(), page.totalItems());
    }
}
