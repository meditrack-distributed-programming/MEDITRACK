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
    void storesNoPasswordOrSecret() {
        assertThat(database.sql("""
                        SELECT column_name FROM information_schema.columns
                        WHERE table_schema = 'public'
                          AND (column_name ILIKE '%pass%' OR column_name ILIKE '%secret%'
                               OR column_name ILIKE '%hash%')
                          -- Hashes of machine secrets and of one-time verification and session
                          -- tokens are the only exceptions; no password of a person is ever stored
                          AND NOT (table_name = 'service_clients' AND column_name = 'secret_hash')
                          AND NOT (table_name = 'email_verifications' AND column_name = 'token_hash')
                          AND NOT (table_name = 'refresh_tokens' AND column_name = 'token_hash')
                        """)
                .query(String.class)
                .list())
                .isEmpty();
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
    void startsWithoutSyntheticData() {
        assertThat(count("app_accounts")).isZero();
    }

    @Test
    void acceptsAnAccountBeforeItsFirstSignIn() {
        UUID account = newAccount("newuser01");

        assertThat(database.sql(
                        "SELECT status FROM app_accounts WHERE id = ? AND ad_object_guid IS NULL")
                .param(account)
                .query(String.class)
                .single())
                .isEqualTo("ACTIVE");
    }

    @Test
    void rejectsARepeatedUserName() {
        newAccount("newuser01");

        assertThatThrownBy(() -> newAccount("newuser01"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsAUserNameWithCapitalLetters() {
        assertThatThrownBy(() -> newAccount("NewUser01"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsAnUnknownRole() {
        UUID account = newAccount("newuser01");

        assertThatThrownBy(() -> database
                        .sql("""
                                INSERT INTO role_assignments (account_id, role, changed_by)
                                VALUES (?, 'ROOT', 'test')
                                """)
                        .param(account)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsASecondAccountForTheSamePatient() {
        link(newAccount("newuser01"), "PAT-TEST-1");
        UUID other = newAccount("newuser02");

        assertThatThrownBy(() -> link(other, "PAT-TEST-1"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void removesTheAssignmentsWithTheAccount() {
        UUID account = newAccount("newuser01");
        link(account, "PAT-TEST-1");

        database.sql("DELETE FROM app_accounts WHERE id = ?").param(account).update();

        assertThat(count("patient_links")).isZero();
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

    private int count(String table) {
        return database.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }
}
