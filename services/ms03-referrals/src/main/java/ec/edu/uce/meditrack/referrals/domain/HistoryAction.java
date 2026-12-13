package ec.edu.uce.meditrack.referrals.domain;

/** What a person did to a referral. A resubmission is not the same action as the first submission. */
public enum HistoryAction {
    SUBMITTED,
    RECEIVED,
    ACCEPTED,
    RETURNED,
    RESUBMITTED,
    CLOSED
}
