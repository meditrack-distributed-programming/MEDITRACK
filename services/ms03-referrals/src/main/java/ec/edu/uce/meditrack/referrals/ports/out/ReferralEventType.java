package ec.edu.uce.meditrack.referrals.ports.out;

/** The events that change a referral. The names are the ones of the contract in {@code events/}. */
public enum ReferralEventType {
    SUBMITTED("ReferralSubmitted"),
    RECEIVED("ReferralReceived"),
    ACCEPTED("ReferralAccepted"),
    RETURNED("ReferralReturned"),
    RESUBMITTED("ReferralResubmitted"),
    CLOSED("ReferralClosed");

    private final String contractName;

    ReferralEventType(String contractName) {
        this.contractName = contractName;
    }

    /** The {@code event_type} written in the message. */
    public String contractName() {
        return contractName;
    }
}
