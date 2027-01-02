package ec.edu.uce.meditrack.tracking.adapters.messaging;

import ec.edu.uce.meditrack.tracking.domain.AlertChannel;
import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.ports.out.AlertDeliveryException;
import ec.edu.uce.meditrack.tracking.ports.out.AlertPublisher;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes each alert on the live channel of the destination facility
 * ({@code meditrack/deadlines/escalations/{facility}}), with QoS 1, so the screens of its receiving
 * coordinators show it at once. The message has ids and times only, no patient data. It connects at
 * the first alert and again after a failure, so a broker that is down never stops MS-05.
 */
class MqttAlertPublisher implements AlertPublisher, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(MqttAlertPublisher.class);

    private final LiveAlertProperties properties;
    private final JsonMapper json;
    private MqttClient client;

    MqttAlertPublisher(LiveAlertProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
    }

    @Override
    public synchronized void publish(DeadlineAlert alert) {
        if (!properties.configured()) {
            return;
        }
        String topic = new AlertChannel(alert.destinationFacilityId()).topic();
        MqttMessage message = new MqttMessage(toNotice(alert).getBytes(StandardCharsets.UTF_8));
        message.setQos(1);
        try {
            // Waits for the confirmation of the broker, for at most the timeout
            connected().publish(topic, message);
        } catch (MqttException e) {
            close();
            throw new AlertDeliveryException("MQTT did not confirm the live alert: reason " + e.getReasonCode(), e);
        }
        log.atInfo().addKeyValue("event", "live_alert_published")
                .addKeyValue("referral_id", alert.referralId())
                .addKeyValue("stage", alert.stage())
                .addKeyValue("topic", topic)
                .log("A live deadline alert was published");
    }

    /** What the screen shows: the referral, its stage and its deadline. */
    String toNotice(DeadlineAlert alert) {
        return json.writeValueAsString(json.createObjectNode()
                .put("event_id", alert.eventId().toString())
                .put("referral_id", alert.referralId().toString())
                .put("stage", alert.stage().name())
                .put("deadline", alert.deadline().toString())
                .put("hours_overdue", alert.hoursOverdue()));
    }

    private MqttClient connected() throws MqttException {
        if (client == null || !client.isConnected()) {
            close();
            // Each replica has its own client id; two connections with one id would drop each other
            MqttClient fresh = new MqttClient(properties.url(), "ms05-tracking-" + UUID.randomUUID(),
                    new MemoryPersistence());
            fresh.setTimeToWait(properties.timeout().toMillis());
            MqttConnectOptions options = new MqttConnectOptions();
            options.setUserName(properties.username());
            options.setPassword(properties.password().toCharArray());
            options.setCleanSession(true);
            options.setConnectionTimeout((int) Math.max(1, properties.timeout().toSeconds()));
            fresh.connect(options);
            client = fresh;
        }
        return client;
    }

    @Override
    public synchronized void close() {
        if (client == null) {
            return;
        }
        try {
            if (client.isConnected()) {
                client.disconnect(500);
            }
            client.close();
        } catch (MqttException e) {
            log.atDebug().log("The MQTT client was already closed");
        } finally {
            client = null;
        }
    }
}
