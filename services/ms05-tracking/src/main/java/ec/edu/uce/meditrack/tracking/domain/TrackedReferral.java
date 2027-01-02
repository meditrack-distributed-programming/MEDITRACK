package ec.edu.uce.meditrack.tracking.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What MS-05 knows about one referral: its stage and since when it waits there. It holds no clinical
 * data (no summary, no reason, no patient id).
 *
 * @param referralId the id of the referral in MS-03
 * @param version the version of the referral; a resubmission raises it by one
 * @param stage the current stage
 * @param waitingSince when the referral entered this stage
 * @param originFacilityId the facility that sent it
 * @param destinationFacilityId the facility that has to receive and review it
 * @param physicianSubject the physician who sent it, to warn them; null only for a row kept before
 *     this field existed
 * @param lastEventId the event of MS-03 that brought this stage
 * @param correlationId the id of the request that caused that event, if any
 */
public record TrackedReferral(
        UUID referralId,
        int version,
        Stage stage,
        Instant waitingSince,
        String originFacilityId,
        String destinationFacilityId,
        String physicianSubject,
        UUID lastEventId,
        String correlationId) {

    public TrackedReferral {
        Objects.requireNonNull(referralId, "referralId");
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(waitingSince, "waitingSince");
        Objects.requireNonNull(originFacilityId, "originFacilityId");
        Objects.requireNonNull(destinationFacilityId, "destinationFacilityId");
        Objects.requireNonNull(lastEventId, "lastEventId");
        if (version < 1) {
            throw new IllegalArgumentException("version must be 1 or more");
        }
    }

    /**
     * True if this state is newer than the stored one: a higher version, or the same version and a
     * later stage. The same event read twice, or an old event read again after a restart, is not
     * newer, so it changes nothing.
     */
    public boolean isNewerThan(TrackedReferral stored) {
        if (version != stored.version) {
            return version > stored.version;
        }
        return stage.comesAfter(stored.stage);
    }
}
