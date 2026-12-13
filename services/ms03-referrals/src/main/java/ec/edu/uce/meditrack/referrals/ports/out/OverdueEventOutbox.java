package ec.edu.uce.meditrack.referrals.ports.out;

/** The outbox for the alert of a referral that nobody received in time; same table, same relay. */
public interface OverdueEventOutbox {

    /**
     * Stores the alert to be published later.
     *
     * @throws ReferralStoreUnavailableException if the database does not answer
     */
    void append(ReceiptOverdueEvent event);
}
