package ec.edu.uce.meditrack.identity.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.identity.domain.EmailVerification;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Migration V5 on a database that already holds data, like QA: a patient who registered before it
 * can still open the link of the email after it. It is skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@Tag("functional")
class RegistrationMigrationTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Test
    void aRegistrationPendingBeforeV5CanStillBeVerified() {
        migrateTo("4");
        DataSource dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        JdbcClient database = JdbcClient.create(dataSource);
        // A pending patient as MS-01 stored it before V5: a random account id and the objectGUID
        UUID oldAccountId = UUID.randomUUID();
        UUID objectGuid = UUID.randomUUID();
        String tokenHash = "a".repeat(64);
        database.sql("""
                        INSERT INTO app_accounts (id, ad_object_guid, username, status)
                        VALUES (?, ?, 'patient.old', 'PENDING')
                        """)
                .params(oldAccountId, objectGuid).update();
        database.sql("""
                        INSERT INTO email_verifications (account_id, email, token_hash, expires_at)
                        VALUES (?, 'old@example.com', ?, now() + interval '1 day')
                        """)
                .params(oldAccountId, tokenHash).update();

        migrateTo("latest");

        JdbcRegistrationRepository registrations = new JdbcRegistrationRepository(database,
                new TransactionTemplate(new JdbcTransactionManager(dataSource)),
                new JdbcOutboxRepository(database, JsonMapper.builder().build()));
        // The link still finds the patient, now under the objectGUID that Keycloak puts in sub
        EmailVerification verification = registrations.findVerification(tokenHash).orElseThrow();
        assertThat(verification.accountId()).isEqualTo(objectGuid);
        assertThat(verification.username()).isEqualTo("patient.old");
        assertThat(registrations.usernameExists("patient.old")).isTrue();
        OutboxEvent activated = OutboxEvent.create(OutboxEvent.PATIENT_ACTIVATED, objectGuid,
                Map.of("account_id", objectGuid.toString()), Instant.now());
        assertThat(registrations.activate(objectGuid, Instant.now(), activated)).isTrue();
    }

    private static void migrateTo(String version) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .target(version)
                .load()
                .migrate();
    }
}
