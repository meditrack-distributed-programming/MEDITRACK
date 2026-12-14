package ec.edu.uce.meditrack.referrals.query;

import java.util.List;

/**
 * One page of referrals.
 *
 * @param totalItems how many referrals match in all, not only in this page
 */
public record ReferralPage(List<ReferralView> items, int page, int size, long totalItems) {}
