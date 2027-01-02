package ec.edu.uce.meditrack.tracking.ports.out;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;

/**
 * Sends an alert to the ones who act on it. Today the adapter is Kafka (the event DeadlineExceeded);
 * another channel, such as MQTT, is one more adapter of this port, without a change in the core.
 */
public interface AlertPublisher {

    /** @throws AlertDeliveryException if the alert could not be sent; it stays pending */
    void publish(DeadlineAlert alert);
}
