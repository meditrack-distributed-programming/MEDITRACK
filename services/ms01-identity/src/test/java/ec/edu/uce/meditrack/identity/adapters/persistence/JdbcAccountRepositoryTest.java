package ec.edu.uce.meditrack.identity.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.identity.TestcontainersConfiguration;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.Role;
import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Reads the synthetic accounts from a real PostgreSQL. Every test is rolled back. */
@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@Transactional
@Tag("functional")
class JdbcAccountRepositoryTest {

    @Autowired
    private AccountRepositoryPort accounts;

    @Autowired
    private JdbcClient database;

    @Test
    void readsTheRolesAndTheFacilityOfAnAccount() {
        Account account = accounts.findByUsername("physician01").orElseThrow();

        assertThat(account.roles()).containsExactly(Role.ORIGINATING_PHYSICIAN);
        assertThat(account.facilityId()).isEqualTo("center-a");
        assertThat(account.active()).isTrue();
        assertThat(account.directoryId()).isNull();
    }

    @Test
    void readsThePatientOfAPatientAccount() {
        Account account = accounts.findByUsername("patient01").orElseThrow();

        assertThat(account.linkedPatient()).contains("PAT-SYN-0001");
        assertThat(account.facilityId()).isNull();
    }

    @Test
    void readsEveryRoleOfAnAccountWithSeveral() {
        database.sql("""
                        INSERT INTO role_assignments (account_id, role, changed_by)
                        SELECT id, 'SUPERVISOR', 'test' FROM app_accounts WHERE username = ?
                        """)
                .param("mtadmin01")
                .update();

        assertThat(accounts.findByUsername("mtadmin01").orElseThrow().roles())
                .containsExactlyInAnyOrder(Role.ADMIN, Role.SUPERVISOR);
    }

    @Test
    void reportsADisabledAccount() {
        database.sql("UPDATE app_accounts SET status = 'DISABLED' WHERE username = 'physician02'")
                .update();

        assertThat(accounts.findByUsername("physician02").orElseThrow().active()).isFalse();
    }

    @Test
    void findsNothingForAnUnknownUser() {
        assertThat(accounts.findByUsername("mtadmin04")).isEmpty();
        assertThat(accounts.findByDirectoryId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void linksTheDirectoryIdentifierOnlyOnce() {
        UUID account = accounts.findByUsername("physician03").orElseThrow().id();
        UUID first = UUID.randomUUID();

        assertThat(accounts.bindDirectoryId(account, first)).isTrue();
        assertThat(accounts.bindDirectoryId(account, UUID.randomUUID())).isFalse();
        assertThat(accounts.findByDirectoryId(first).orElseThrow().id()).isEqualTo(account);
    }
}
