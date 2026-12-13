package ec.edu.uce.meditrack.referrals.ports.out;

/**
 * The outbox of events. An event is stored in the same transaction as the change that caused it,
 * and a relay publishes it to Kafka afterwards, so no change is ever lost or announced without
 * having happened.
 */
public interface EventOutbox {

    /**
     * Stores an event to be published later.
     *
     * @throws ReferralStoreUnavailableException if the database does not answer
     */
    void append(ReferralEvent event);
}
