package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.OutboxEvent;

/** Delivers an event to the automation that reacts to it (n8n). */
public interface EventPublisherPort {

    /**
     * Whether events can be sent now: a receiver is configured and it is not known to be down. When
     * it is false the events wait in the outbox without spending their attempts. It is asked again
     * before each event.
     */
    boolean enabled();

    /**
     * Sends one event.
     *
     * @throws ec.edu.uce.meditrack.identity.domain.EventDeliveryException if the receiver does not
     *     accept the event in time
     */
    void publish(OutboxEvent event);
}
