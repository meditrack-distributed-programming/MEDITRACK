package ec.edu.uce.meditrack.referrals.query;

import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import java.time.Instant;
import java.util.UUID;

/**
 * A referral as the read model keeps it. It carries only what the events carry: the synthetic
 * patient id and the facility ids, never a name.
 *
 * @param authorizationCode only for an EXTERNAL referral; null otherwise
 * @param summary null when the viewer may not read it
 * @param version the round of submission: 1, then one more for each resubmission
 * @param updatedAt the moment of the last change
 */
public record ReferralView(
        UUID id,
        String patientId,
        String originFacilityId,
        String destinationFacilityId,
        ReferralType referralType,
        String authorizationCode,
        String summary,
        ReferralStatus status,
        int version,
        String physicianSubject,
        Instant submittedAt,
        Instant updatedAt,
        Instant receiptDeadline) {

    public ReferralView withoutSummary() {
        return new ReferralView(id, patientId, originFacilityId, destinationFacilityId, referralType,
                authorizationCode, null, status, version, physicianSubject, submittedAt, updatedAt,
                receiptDeadline);
    }
}
