package ec.edu.uce.meditrack.identity.ports.in;

/** Delivery of the events waiting in the outbox. */
public interface RelayOutboxUseCase {

    /**
     * Tries to deliver the events that are due.
     *
     * @return number of events delivered in this round
     */
    int relayDue();
}
