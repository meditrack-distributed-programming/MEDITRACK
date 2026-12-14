package ec.edu.uce.meditrack.referrals.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import ec.edu.uce.meditrack.referrals.ports.in.RaiseOverdueAlerts;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The detector of referrals that nobody received in time, with a real PostgreSQL: it raises each alert
 * once, only for the referrals that are still waiting, and writes the message of the contract.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class OverdueAlertsTest {

    @Autowired
    private RaiseOverdueAlerts detector;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JsonMapper json;

    @Test
    void raisesTheAlertOnlyForAReferralStillWaitingAndOnlyOnce() {
        UUID late = referral("SUBMITTED", 1, "30 hours");
        UUID alreadyReceived = referral("RECEIVED", 1, "30 hours");
        UUID recent = referral("SUBMITTED", 1, "1 hour");

        detector.raiseDue();
        detector.raiseDue();

        assertThat(alertsOf(late)).isEqualTo(1);
        assertThat(eventsOf(late)).isEqualTo(1);
        assertThat(alertsOf(alreadyReceived)).isZero();
        assertThat(alertsOf(recent)).isZero();
        assertThat(eventsOf(recent)).isZero();
    }

    @Test
    void aResubmissionStartsANewDeadlineAndCanRaiseANewAlert() {
        UUID id = referral("SUBMITTED", 1, "30 hours");
        detector.raiseDue();

        // The referral was returned and sent again: version 2, waiting since a long time ago again
        jdbc.update("UPDATE referrals SET version = 2, submitted_at = now() - interval '26 hours' "
                + "WHERE id = ?", id);
        detector.raiseDue();

        assertThat(alertsOf(id)).isEqualTo(2);
        assertThat(eventsOf(id)).isEqualTo(2);
    }

    @Test
    void theMessageHasExactlyTheFieldsOfTheContractAndNoPatientData() throws Exception {
        // Half an hour more, so a small difference between the clocks of Docker and the test cannot change the hours
        UUID id = referral("SUBMITTED", 1, "30 hours 30 minutes");
        detector.raiseDue();

        JsonNode message = json.readTree(jdbc.queryForObject(
                "SELECT payload::text FROM outbox_events WHERE aggregate_id = ?", String.class, id));
        JsonNode contract = json.readTree(Files.readString(Path.of("events/receipt-overdue.schema.json")));

        assertThat(message.get("event_type").asString()).isEqualTo("ReceiptOverdue");
        assertThat(message.get("aggregate_id").asString()).isEqualTo(id.toString());
        assertThat(fieldsOf(message.get("payload")))
                .isEqualTo(fieldsOf(contract.at("/properties/payload/properties")));
        assertThat(message.get("payload").get("hours_overdue").asInt()).isEqualTo(6);
        assertThat(message.get("payload").get("physician_subject").asString()).isEqualTo("sub-physician");
    }

    private static Set<String> fieldsOf(JsonNode object) {
        return new HashSet<>(object.propertyNames());
    }

    /** A referral that was submitted that long ago. */
    private UUID referral(String status, int version, String waited) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO referrals (id, patient_id, origin_facility_id, destination_facility_id, "
                + "referral_type, summary, status, version, physician_subject, submitted_at, updated_at) "
                + "VALUES (?, 'PAT-SYN-0001', 'center-a', 'hospital-b', 'INTERNAL', 'Suspected fracture', ?, ?, "
                + "'sub-physician', now() - ?::interval, now())", id, status, version, waited);
        return id;
    }

    private int alertsOf(UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM overdue_alerts WHERE referral_id = ?", Integer.class, id);
    }

    private int eventsOf(UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ? "
                + "AND event_type = 'ReceiptOverdue'", Integer.class, id);
    }
}
