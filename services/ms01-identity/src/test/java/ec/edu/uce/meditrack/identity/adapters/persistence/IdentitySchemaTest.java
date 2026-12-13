package ec.edu.uce.meditrack.identity.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Checks the tables and rules created by the migrations. Every test is rolled back. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@Tag("functional")
class IdentitySchemaTest {

    @Autowired
    private JdbcClient database;

    @Test
    void createsTheIdentityTables() {
        assertThat(database.sql("""
                        SELECT table_name FROM information_schema.tables
                        WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                        """)
                .query(String.class)
                .list())
                .containsExactlyInAnyOrder(
                        "app_accounts", "role_assignments", "facility_scopes", "patient_links",
                        "service_clients", "email_verifications", "outbox_events",
                        "refresh_tokens");
    }

    @Test
    void refusesASecretThatIsNotHashed() {
        assertThatThrownBy(() -> database.sql("""
                        INSERT INTO service_clients (client_id, secret_hash, scopes)
                        VALUES ('plain', 'a-plain-secret', 'notifications:create')
                        """)
                .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsARepeatedUserName() {
        newAccount("newuser01");

        assertThatThrownBy(() -> newAccount("newuser01"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsASecondAccountForTheSamePatient() {
        link(newAccount("newuser01"), "PAT-TEST-1");
        UUID other = newAccount("newuser02");

        assertThatThrownBy(() -> link(other, "PAT-TEST-1"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private UUID newAccount(String username) {
        return database.sql("INSERT INTO app_accounts (username) VALUES (?) RETURNING id")
                .param(username)
                .query(UUID.class)
                .single();
    }

    private void link(UUID account, String patient) {
        database.sql("""
                        INSERT INTO patient_links (account_id, patient_id, changed_by)
                        VALUES (?, ?, 'test')
                        """)
                .param(account)
                .param(patient)
                .update();
    }
}
