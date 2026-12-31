package ec.edu.uce.meditrack.audit.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.audit.TestcontainersConfiguration;
import ec.edu.uce.meditrack.audit.model.AuditRecord;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/** The database itself refuses to change or remove an entry of the trail, whatever the code does. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class AuditSchemaTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AuditRecordRepository records;

    @Test
    void anEntryCannotBeUpdatedDeletedNorTruncated() {
        UUID eventId = UUID.randomUUID();
        assertThat(records.append(new AuditRecord(eventId, "ms03", "REFERRAL_SUBMITTED", "referral",
                UUID.randomUUID().toString(), "sub-p1", "ORIGINATING_PHYSICIAN", Instant.now(), "test")))
                .isTrue();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE audit_records SET actor_subject = 'someone-else' WHERE source_event_id = ?", eventId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_records WHERE source_event_id = ?", eventId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE audit_records"))
                .isInstanceOf(DataAccessException.class);

        assertThat(jdbc.queryForObject("SELECT actor_subject FROM audit_records WHERE source_event_id = ?",
                String.class, eventId)).isEqualTo("sub-p1");
    }
}
