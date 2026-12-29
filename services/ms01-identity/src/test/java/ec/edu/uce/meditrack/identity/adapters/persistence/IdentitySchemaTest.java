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
    void keepsOnlyTheTablesOfTheRegistration() {
        // The tables of the old sign-in are dropped by V5 (US-57)
        assertThat(database.sql("""
                        SELECT table_name FROM information_schema.tables
                        WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                        """)
                .query(String.class)
                .list())
                .containsExactlyInAnyOrder("email_verifications", "outbox_events");
    }

    @Test
    void rejectsARepeatedUserName() {
        register("newuser01");

        assertThatThrownBy(() -> register("newuser01"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsAUserNameWithCapitals() {
        assertThatThrownBy(() -> register("NewUser02"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void register(String username) {
        database.sql("""
                        INSERT INTO email_verifications
                            (account_id, username, email, token_hash, expires_at)
                        VALUES (?, ?, 'someone@example.com', ?, now() + interval '1 day')
                        """)
                .param(UUID.randomUUID())
                .param(username)
                .param("%064x".formatted(System.nanoTime()))
                .update();
    }
}
