package ec.edu.uce.meditrack.tracking.ports.out;

import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import java.util.Optional;
import java.util.UUID;

/** Where the view of the referrals is kept: one row per referral. */
public interface ReferralTrackingStore {

    Optional<TrackedReferral> find(UUID referralId);

    /** Writes the referral, replacing what was kept for it. */
    void save(TrackedReferral referral);
}
