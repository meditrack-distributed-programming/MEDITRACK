package ec.edu.uce.meditrack.referrals.query;

import java.util.Optional;
import java.util.UUID;

/**
 * Where the referrals are read from. Both operations apply the scope of the viewer themselves: a
 * referral the viewer may not see is never returned, so the caller cannot forget the filter.
 */
public interface ReferralReadStore {

    /**
     * @return the referrals that match, newest change first
     * @throws ReadModelUnavailableException if the read model does not answer
     */
    ReferralPage search(Viewer viewer, ReferralSearch search);

    /**
     * @return the referral with its history, or empty when it does not exist or is outside the scope
     * @throws ReadModelUnavailableException if the read model does not answer
     */
    Optional<ReferralDetailView> findById(Viewer viewer, UUID id);
}
