package ec.edu.uce.meditrack.referrals.ports.out;

/** Publishes the events of the outbox to the message broker (Kafka). */
public interface EventPublisher {

    /**
     * Whether events can be sent now: a broker is configured and it is not known to be down. When it
     * is false the events wait in the outbox without spending their attempts. It is asked again before
     * each event.
     */
    boolean enabled();

    /**
     * Sends one event and waits for the broker to confirm it.
     *
     * @throws EventDeliveryException if the broker does not confirm it in time
     */
    void publish(PendingEvent event);
}
