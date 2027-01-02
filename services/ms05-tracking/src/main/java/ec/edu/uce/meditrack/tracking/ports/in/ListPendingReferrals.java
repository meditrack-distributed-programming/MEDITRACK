package ec.edu.uce.meditrack.tracking.ports.in;

import ec.edu.uce.meditrack.tracking.domain.PendingReferral;
import java.util.List;

/** The referrals that wait for one destination facility, the most urgent first (SRS FR-028). */
public interface ListPendingReferrals {

    /** The most lines one answer has; a facility with more sees the most urgent ones. */
    int MAX_LINES = 200;

    /**
     * The referrals that wait for the receipt or the review of the facility.
     *
     * @param destinationFacilityId the facility of the coordinator, taken from their token
     */
    List<PendingReferral> pendingAt(String destinationFacilityId);
}
