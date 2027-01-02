package ec.edu.uce.meditrack.tracking.ports.in;

import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;

/** Keeps the stage of a referral up to date with what an event of MS-03 says. */
public interface TrackReferral {

    /**
     * Applies the state that an event reports.
     *
     * @return true if the view changed, false if the event was not newer (read twice, or old)
     */
    boolean track(TrackedReferral observed);
}
