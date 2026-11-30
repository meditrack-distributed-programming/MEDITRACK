package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.OutboxEvent;

/** Delivers an event to the automation that reacts to it (n8n). */
public interface EventPublisherPort {

    /** Whether a receiver is configured; without one the events wait in the outbox. */
    boolean enabled();

    /**
     * Sends one event.
     *
     * @throws ec.edu.uce.meditrack.identity.domain.EventDeliveryException if the receiver does not
     *     accept the event in time
     */
    void publish(OutboxEvent event);
}
