package ec.edu.uce.meditrack.tracking.ports.out;

import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Where the view of the referrals is kept: one row per referral. */
public interface ReferralTrackingStore {

    Optional<TrackedReferral> find(UUID referralId);

    /** Writes the referral, replacing what was kept for it. */
    void save(TrackedReferral referral);

    /**
     * The referrals that are in the stage since before the given time and have no alert yet for their
     * version and that stage, the oldest first.
     */
    List<TrackedReferral> findOverdueWithoutAlert(Stage stage, Instant waitingBefore, int limit);

    /**
     * The referrals whose destination is the facility and that are in one of the stages, the
     * oldest first.
     */
    List<TrackedReferral> findWaitingAt(String destinationFacilityId, List<Stage> stages, int limit);
}
