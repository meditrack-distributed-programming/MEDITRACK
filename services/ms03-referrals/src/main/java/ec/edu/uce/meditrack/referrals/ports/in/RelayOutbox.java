package ec.edu.uce.meditrack.referrals.ports.in;

/** Use case: publish the events that were stored with the changes of the referrals. */
public interface RelayOutbox {

    /**
     * One round of the relay.
     *
     * @return how many events the broker confirmed in this round
     */
    int relayDue();
}
