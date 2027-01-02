package ec.edu.uce.meditrack.tracking.adapters.messaging;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.ports.out.AlertDeliveryException;
import ec.edu.uce.meditrack.tracking.ports.out.AlertPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends each alert to its two channels, as one more adapter of the port (the core does not change).
 * Kafka comes first and decides: if it fails, the alert stays pending and the next check sends it
 * again. MQTT is the live notice on the screens of the coordinators; if it fails, the alert still
 * counts as sent, because the list of MS-05 shows it anyway and n8n warns the physician from Kafka.
 */
class AlertFanOut implements AlertPublisher, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AlertFanOut.class);

    private final AlertPublisher events;
    private final AlertPublisher live;

    AlertFanOut(AlertPublisher events, AlertPublisher live) {
        this.events = events;
        this.live = live;
    }

    @Override
    public void publish(DeadlineAlert alert) {
        events.publish(alert);
        try {
            live.publish(alert);
        } catch (AlertDeliveryException e) {
            log.atWarn().addKeyValue("event", "live_alert_failed")
                    .addKeyValue("referral_id", alert.referralId())
                    .addKeyValue("stage", alert.stage())
                    .log("The live alert was not delivered; the list of the coordinators still shows it");
        }
    }

    @Override
    public void close() throws Exception {
        try {
            if (events instanceof AutoCloseable closeable) {
                closeable.close();
            }
        } finally {
            if (live instanceof AutoCloseable closeable) {
                closeable.close();
            }
        }
    }
}
