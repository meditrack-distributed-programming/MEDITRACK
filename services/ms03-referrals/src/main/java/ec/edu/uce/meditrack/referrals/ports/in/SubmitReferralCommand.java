package ec.edu.uce.meditrack.referrals.ports.in;

/**
 * What the physician writes. The values are plain text here; the use case turns them into the
 * values of the domain, which refuse a wrong one.
 *
 * @param authorizationCode null for an internal referral
 */
public record SubmitReferralCommand(
        String patientId, String destinationFacilityId, String authorizationCode, String summary) {}
