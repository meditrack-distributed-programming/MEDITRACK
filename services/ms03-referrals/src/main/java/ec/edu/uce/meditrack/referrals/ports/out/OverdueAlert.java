package ec.edu.uce.meditrack.referrals.ports.out;

import java.time.Instant;
import java.util.UUID;

/**
 * A referral that the destination did not receive in time. It holds the fields of the alert and
 * nothing else: no patient data and no summary.
 *
 * @param version version of the referral when the alert was raised; a resubmission raises a new one
 * @param physicianSubject who must be told, the physician who sent the referral
 * @param hoursOverdue whole hours past the deadline
 */
public record OverdueAlert(
        UUID referralId,
        int version,
        String originFacilityId,
        String destinationFacilityId,
        String physicianSubject,
        Instant receiptDeadline,
        int hoursOverdue) {}
