package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.ports.in.SubmitReferralCommand;
import jakarta.validation.constraints.NotBlank;

/**
 * Body of {@code POST /api/v1/referrals} (schema SubmitReferralRequest of openapi.yaml). Here only
 * the presence of the fields is checked; their format is a rule of the domain.
 */
record SubmitReferralRequest(
        @NotBlank String patientId,
        @NotBlank String destinationFacilityId,
        String authorizationCode,
        @NotBlank String summary) {

    SubmitReferralCommand toCommand() {
        return new SubmitReferralCommand(patientId, destinationFacilityId, authorizationCode, summary);
    }
}
