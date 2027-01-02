package ec.edu.uce.meditrack.tracking.application;

import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import ec.edu.uce.meditrack.tracking.ports.in.TrackReferral;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.util.Optional;

/**
 * Keeps the view of a referral up to date. The consumer is idempotent: an event is applied only if
 * it is newer than what is kept (the rule lives in {@link TrackedReferral#isNewerThan}), so the same
 * event read twice, or an old one read again, changes nothing.
 *
 * <p>Kafka sends the events of one referral to one partition, in order, and one partition is read by
 * one consumer at a time, so two replicas never write the same referral at once.
 */
public final class TrackReferralService implements TrackReferral {

    private final ReferralTrackingStore store;

    public TrackReferralService(ReferralTrackingStore store) {
        this.store = store;
    }

    @Override
    public boolean track(TrackedReferral observed) {
        Optional<TrackedReferral> stored = store.find(observed.referralId());
        if (stored.isPresent() && !observed.isNewerThan(stored.get())) {
            return false;
        }
        store.save(observed);
        return true;
    }
}
