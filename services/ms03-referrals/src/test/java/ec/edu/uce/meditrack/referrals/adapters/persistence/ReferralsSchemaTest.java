package ec.edu.uce.meditrack.referrals.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A fresh database migrates, and it refuses what the contract does not allow: the rules of the API are
 * repeated in the tables, so no bug can store a referral that the API would never accept.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class ReferralsSchemaTest {

    @Autowired
    private JdbcTemplate jdbc;

    // --- migration

    @Test
    void aFreshDatabaseHasEveryTableAfterTwoMigrations() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' "
                        + "AND table_name <> 'flyway_schema_history' ORDER BY table_name", String.class);
        assertThat(tables).containsExactly(
                "outbox_events", "overdue_alerts", "referral_history", "referrals");

        List<String> applied = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank",
                String.class);
        assertThat(applied).containsExactly("1", "2");
    }

    @Test
    void aStatementThatTakesLongerThanFiveSecondsIsCancelled() {
        long start = System.nanoTime();

        assertThatThrownBy(() -> jdbc.execute("SELECT pg_sleep(8)"))
                .isInstanceOf(DataAccessException.class);

        long seconds = (System.nanoTime() - start) / 1_000_000_000L;
        assertThat(seconds).isBetween(4L, 7L);
    }

    // --- referrals

    @Test
    void refusesAPatientIdThatIsNotSynthetic() {
        for (String patient : List.of("PAT-SYN-001", "pat-syn-0001", "1234")) {
            assertRejected("patient '" + patient + "'",
                    insert("?", "'center-a'", "'hospital-b'", "'INTERNAL'", "NULL", "'Summary'",
                            "'SUBMITTED'", "1", "'sub-physician'"), UUID.randomUUID(), patient);
        }
    }

    @Test
    void refusesADestinationEqualToTheOrigin() {
        assertRejected("same facility",
                insert("'PAT-SYN-0001'", "'center-a'", "'center-a'", "'INTERNAL'", "NULL",
                        "'Summary'", "'SUBMITTED'", "1", "'sub-physician'"), UUID.randomUUID());
    }

    @Test
    void refusesAnUnknownTypeAndAnExternalReferralWithoutCode() {
        assertRejected("unknown type",
                insert("'PAT-SYN-0001'", "'center-a'", "'hospital-b'", "'ABROAD'", "NULL",
                        "'Summary'", "'SUBMITTED'", "1", "'sub-physician'"), UUID.randomUUID());
        assertRejected("external without code",
                insert("'PAT-SYN-0001'", "'center-a'", "'hospital-b'", "'EXTERNAL'", "NULL",
                        "'Summary'", "'SUBMITTED'", "1", "'sub-physician'"), UUID.randomUUID());
    }

    // --- history

    @Test
    void acceptsTheTimelineOfAReturnedAndResubmittedReferral() {
        UUID id = insertReferral();

        history(id, 0, "SUBMITTED", null, "SUBMITTED", 1, "ORIGINATING_PHYSICIAN", null);
        history(id, 1, "RECEIVED", "SUBMITTED", "RECEIVED", 1, "RECEIVING_COORDINATOR", null);
        history(id, 2, "RETURNED", "RECEIVED", "RETURNED", 1, "RECEIVING_COORDINATOR", "Missing digit");
        history(id, 3, "RESUBMITTED", "RETURNED", "SUBMITTED", 2, "ORIGINATING_PHYSICIAN", null);

        assertThat(jdbc.queryForList(
                "SELECT action FROM referral_history WHERE referral_id = ? ORDER BY seq",
                String.class, id))
                .containsExactly("SUBMITTED", "RECEIVED", "RETURNED", "RESUBMITTED");
    }

    @Test
    void onlyAReturnHasAReasonAndItIsNeverBlank() {
        UUID id = insertReferral();

        assertHistoryRejected("reason on a receipt", id, 1, "RECEIVED", "SUBMITTED", "RECEIVED", 1,
                "RECEIVING_COORDINATOR", "Because");
        assertHistoryRejected("return without reason", id, 1, "RETURNED", "RECEIVED", "RETURNED", 1,
                "RECEIVING_COORDINATOR", null);
        assertHistoryRejected("blank reason", id, 1, "RETURNED", "RECEIVED", "RETURNED", 1,
                "RECEIVING_COORDINATOR", "   ");
    }

    @Test
    void anEntryCanNeverBeChangedOrRemoved() {
        UUID id = insertReferral();
        history(id, 0, "SUBMITTED", null, "SUBMITTED", 1, "ORIGINATING_PHYSICIAN", null);

        assertRejected("update",
                "UPDATE referral_history SET actor_subject = 'someone-else' WHERE referral_id = ?", id);
        assertRejected("delete", "DELETE FROM referral_history WHERE referral_id = ?", id);
        assertThat(jdbc.queryForObject(
                "SELECT actor_subject FROM referral_history WHERE referral_id = ?", String.class, id))
                .isEqualTo("sub-physician");
    }

    // --- overdue alerts

    @Test
    void aReferralRaisesOneAlertPerVersion() {
        UUID id = insertReferral();
        String sql = "INSERT INTO overdue_alerts (referral_id, version, receipt_deadline, hours_overdue) "
                + "VALUES (?, ?, now(), 2)";

        jdbc.update(sql, id, 1);
        jdbc.update(sql, id, 2);

        assertRejected("same version twice", sql, id, 1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM overdue_alerts WHERE referral_id = ?", Integer.class, id))
                .isEqualTo(2);
    }

    // --- outbox

    @Test
    void theOutboxKeepsTheOrderOfCreation() {
        UUID aggregate = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        jdbc.update(outbox("'ReferralSubmitted'", "'corr-1'", "'{}'"), first, aggregate);
        jdbc.update(outbox("'ReferralReceived'", "'corr-1'", "'{}'"), second, aggregate);

        assertThat(jdbc.queryForList(
                "SELECT id FROM outbox_events WHERE aggregate_id = ? ORDER BY sequence_no",
                UUID.class, aggregate)).containsExactly(first, second);
        assertThat(jdbc.queryForObject(
                "SELECT published_at IS NULL AND attempts = 0 FROM outbox_events WHERE id = ?",
                Boolean.class, first)).isTrue();
    }

    // --- helpers

    private UUID insertReferral() {
        UUID id = UUID.randomUUID();
        jdbc.update(insert("'PAT-SYN-0001'", "'center-a'", "'hospital-b'", "'INTERNAL'", "NULL",
                "'Suspected fracture'", "'SUBMITTED'", "1", "'sub-physician'"), id);
        return id;
    }

    /** An INSERT whose first parameter is the id; the rest are the SQL literals given. */
    private static String insert(String patient, String origin, String destination, String type,
            String code, String summary, String status, String version, String physician) {
        return "INSERT INTO referrals (id, patient_id, origin_facility_id, destination_facility_id, "
                + "referral_type, authorization_code, summary, status, version, physician_subject, "
                + "submitted_at, updated_at) VALUES (?, " + patient + ", " + origin + ", "
                + destination + ", " + type + ", " + code + ", " + summary + ", " + status + ", "
                + version + ", " + physician + ", now(), now())";
    }

    private void history(UUID id, int seq, String action, String from, String to, int version,
            String role, String reason) {
        jdbc.update(historySql(), id, seq, action, from, to, version, "sub-physician", role,
                "center-a", reason);
    }

    private void assertHistoryRejected(String what, UUID id, int seq, String action, String from,
            String to, int version, String role, String reason) {
        assertThatThrownBy(() -> history(id, seq, action, from, to, version, role, reason))
                .as(what)
                .isInstanceOf(DataAccessException.class);
    }

    private static String historySql() {
        return "INSERT INTO referral_history (referral_id, seq, action, from_status, to_status, "
                + "version, actor_subject, actor_role, facility_id, reason, occurred_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())";
    }

    private static String outbox(String type, String correlation, String payload) {
        return "INSERT INTO outbox_events (id, aggregate_id, event_type, version, correlation_id, "
                + "payload) VALUES (?, ?, " + type + ", 1, " + correlation + ", " + payload + "::jsonb)";
    }

    private void assertRejected(String what, String sql, Object... args) {
        assertThatThrownBy(() -> jdbc.update(sql, args))
                .as(what)
                .isInstanceOf(DataAccessException.class);
    }
}
