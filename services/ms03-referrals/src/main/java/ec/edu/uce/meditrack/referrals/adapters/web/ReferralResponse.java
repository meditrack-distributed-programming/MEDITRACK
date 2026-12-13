package ec.edu.uce.meditrack.referrals.adapters.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.query.ReferralView;
import java.time.Instant;
import java.util.UUID;

/** A referral as the API shows it (schema Referral of openapi.yaml). */
@JsonInclude(JsonInclude.Include.NON_NULL)
record ReferralResponse(
        UUID id,
        String patientId,
        String originFacilityId,
        String destinationFacilityId,
        String referralType,
        String authorizationCode,
        String summary,
        String status,
        int version,
        String physicianSubject,
        Instant submittedAt,
        Instant updatedAt,
        Instant receiptDeadline) {

    static ReferralResponse from(Referral referral) {
        return new ReferralResponse(
                referral.id(),
                referral.patientId().value(),
                referral.originFacilityId().value(),
                referral.destinationFacilityId().value(),
                referral.referralType().name(),
                referral.authorization().map(code -> code.value()).orElse(null),
                referral.summary(),
                referral.status().name(),
                referral.version(),
                referral.physicianSubject(),
                referral.submittedAt(),
                referral.updatedAt(),
                referral.receiptDeadline());
    }

    static ReferralResponse from(ReferralView referral) {
        return new ReferralResponse(
                referral.id(),
                referral.patientId(),
                referral.originFacilityId(),
                referral.destinationFacilityId(),
                referral.referralType().name(),
                referral.authorizationCode(),
                referral.summary(),
                referral.status().name(),
                referral.version(),
                referral.physicianSubject(),
                referral.submittedAt(),
                referral.updatedAt(),
                referral.receiptDeadline());
    }
}
