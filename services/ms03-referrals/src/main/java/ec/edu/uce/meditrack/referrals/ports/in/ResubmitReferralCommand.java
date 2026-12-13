package ec.edu.uce.meditrack.referrals.ports.in;

/**
 * What the physician corrects. A null field keeps the value the referral already has.
 *
 * @param destinationFacilityId the new destination, or null to keep the current one
 * @param authorizationCode the new code, or null to keep the current one
 * @param summary the new summary, or null to keep the current one
 */
public record ResubmitReferralCommand(
        String destinationFacilityId, String authorizationCode, String summary) {}
