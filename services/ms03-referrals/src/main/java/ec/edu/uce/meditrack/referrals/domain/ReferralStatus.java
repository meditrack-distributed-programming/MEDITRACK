package ec.edu.uce.meditrack.referrals.domain;

/** Where a referral is in its life. CLOSED is final. */
public enum ReferralStatus {
    /** Sent by the physician and waiting for the destination. */
    SUBMITTED,
    /** The destination coordinator confirmed that it arrived. */
    RECEIVED,
    /** The destination agreed to take the patient. */
    ACCEPTED,
    /** The destination asked the origin to correct the referral. */
    RETURNED,
    /** The origin coordinator finished it. Nothing can change after this. */
    CLOSED
}
