package ec.edu.uce.meditrack.tracking.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The alert that a referral waited too long in one stage. There is at most one for each referral,
 * version and stage: a new alert only comes with a new stage or a resubmission. It carries no
 * patient data.
 *
 * @param eventId the id of the DeadlineExceeded event; it stays the same if the event is sent again
 * @param referralId the referral that waits
 * @param version its version
 * @param stage the stage where it waits too long
 * @param waitingSince when it entered that stage
 * @param deadline when its limit ended
 * @param originFacilityId the facility that sent it
 * @param destinationFacilityId the facility that has to act
 * @param physicianSubject the physician who sent it, or null if unknown
 * @param correlationId the id of the request of the last event, if any
 * @param raisedAt when MS-05 raised the alert
 */
public record DeadlineAlert(
        UUID eventId,
        UUID referralId,
        int version,
        Stage stage,
        Instant waitingSince,
        Instant deadline,
        String originFacilityId,
        String destinationFacilityId,
        String physicianSubject,
        String correlationId,
        Instant raisedAt) {

    public DeadlineAlert {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(referralId, "referralId");
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(waitingSince, "waitingSince");
        Objects.requireNonNull(deadline, "deadline");
        Objects.requireNonNull(originFacilityId, "originFacilityId");
        Objects.requireNonNull(destinationFacilityId, "destinationFacilityId");
        Objects.requireNonNull(raisedAt, "raisedAt");
    }

    /** The alert of a referral whose limit in its current stage ended. */
    public static DeadlineAlert raise(TrackedReferral referral, Duration limit, UUID eventId, Instant now) {
        return new DeadlineAlert(eventId, referral.referralId(), referral.version(), referral.stage(),
                referral.waitingSince(), referral.waitingSince().plus(limit), referral.originFacilityId(),
                referral.destinationFacilityId(), referral.physicianSubject(), referral.correlationId(), now);
    }

    /** Whole hours between the deadline and the moment the alert was raised. */
    public long hoursOverdue() {
        return Math.max(0, Duration.between(deadline, raisedAt).toHours());
    }
}
