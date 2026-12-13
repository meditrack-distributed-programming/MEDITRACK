package ec.edu.uce.meditrack.referrals.query;

import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import java.util.List;

/**
 * One referral with its timeline.
 *
 * @param history oldest first; resubmissions add entries and none is removed
 */
public record ReferralDetailView(ReferralView referral, List<HistoryEntry> history) {}
