package ec.edu.uce.meditrack.tracking.adapters.web;

import ec.edu.uce.meditrack.tracking.domain.PendingReferral;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One line of the list, as the API sends it (schema PendingReferral of openapi.yaml). Ids, stage and
 * times only: no patient data.
 */
record PendingReferralResponse(
        UUID referralId,
        String stage,
        Instant waitingSince,
        Instant deadline,
        long elapsedHours,
        boolean overdue,
        String originFacilityId) {

    static PendingReferralResponse from(PendingReferral line) {
        return new PendingReferralResponse(line.referralId(), line.stage().name(), line.waitingSince(),
                line.deadline(), line.elapsedHours(), line.overdue(), line.originFacilityId());
    }

    /** The whole answer: the lines, the most urgent first. */
    record Page(List<PendingReferralResponse> items) {

        static Page from(List<PendingReferral> lines) {
            return new Page(lines.stream().map(PendingReferralResponse::from).toList());
        }
    }
}
