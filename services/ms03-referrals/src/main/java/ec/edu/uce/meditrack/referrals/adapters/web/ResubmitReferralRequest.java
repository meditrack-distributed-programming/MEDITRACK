package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.ports.in.ResubmitReferralCommand;

/**
 * Optional body of {@code POST /api/v1/referrals/{id}/resubmit} (schema ResubmitReferralRequest of
 * openapi.yaml). A field that is absent keeps the value the referral has; the rules on the values
 * belong to the domain.
 */
record ResubmitReferralRequest(
        String destinationFacilityId, String authorizationCode, String summary) {

    static ResubmitReferralCommand toCommand(ResubmitReferralRequest request) {
        return request == null
                ? new ResubmitReferralCommand(null, null, null)
                : new ResubmitReferralCommand(
                        request.destinationFacilityId(), request.authorizationCode(), request.summary());
    }
}
