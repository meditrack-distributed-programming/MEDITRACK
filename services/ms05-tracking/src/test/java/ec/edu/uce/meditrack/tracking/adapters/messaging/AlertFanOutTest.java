package ec.edu.uce.meditrack.tracking.adapters.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.ports.out.AlertDeliveryException;
import ec.edu.uce.meditrack.tracking.ports.out.AlertPublisher;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Kafka decides whether an alert was sent; the live notice in MQTT never keeps it pending. */
class AlertFanOutTest {

    @Test
    void kafkaDecidesAndAFailedLiveNoticeOnlyLeavesAWarning() {
        DeadlineAlert alert = alert();
        List<DeadlineAlert> sentToKafka = new ArrayList<>();
        AlertPublisher failing = ignored -> {
            throw new AlertDeliveryException("the channel is down", null);
        };

        // MQTT is down: the alert still counts as sent, because Kafka confirmed it
        new AlertFanOut(sentToKafka::add, failing).publish(alert);
        assertThat(sentToKafka).containsExactly(alert);

        // Kafka is down: the alert stays pending and no live notice goes out before the event
        List<DeadlineAlert> sentLive = new ArrayList<>();
        assertThatThrownBy(() -> new AlertFanOut(failing, sentLive::add).publish(alert))
                .isInstanceOf(AlertDeliveryException.class);
        assertThat(sentLive).isEmpty();
    }

    private static DeadlineAlert alert() {
        Instant waitingSince = Instant.parse("2027-01-02T08:00:00Z");
        Instant deadline = waitingSince.plus(Duration.ofHours(72));
        return new DeadlineAlert(UUID.randomUUID(), UUID.randomUUID(), 1, Stage.SUBMITTED, waitingSince, deadline,
                "hc-a", "hosp-b", "physician-subject", null, deadline.plusSeconds(60));
    }
}
