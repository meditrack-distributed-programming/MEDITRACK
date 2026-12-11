package ec.edu.uce.meditrack.identity.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.identity.TestcontainersConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/** Checks that the synthetic data matches the synthetic users of the directory. */
@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class SyntheticSeedTest {

    private static final Path DIRECTORY_USERS = Path.of("../../deploy/samba-ad/scripts/users.csv");

    private static final Map<String, String> ROLE_OF_UNIT = Map.of(
            "OriginatingPhysicians", "ORIGINATING_PHYSICIAN",
            "OriginatingCoordinators", "ORIGINATING_COORDINATOR",
            "ReceivingCoordinators", "RECEIVING_COORDINATOR",
            "Patients", "PATIENT",
            "Supervisors", "SUPERVISOR",
            "Administrators", "ADMIN");

    @Autowired
    private JdbcClient database;

    @Autowired
    private DataSource dataSource;

    @Test
    void coversTheSixRolesAndTheThreeFacilities() {
        assertThat(count("SELECT count(*) FROM app_accounts")).isBetween(20, 40);
        assertThat(strings("SELECT DISTINCT role FROM role_assignments"))
                .containsExactlyInAnyOrderElementsOf(ROLE_OF_UNIT.values());
        assertThat(strings("SELECT DISTINCT facility_id FROM facility_scopes"))
                .containsExactlyInAnyOrder("center-a", "hospital-b", "hospital-c");
    }

    @Test
    void givesEveryAccountTheRoleOfItsDirectoryUnit() throws IOException {
        Map<String, String> expected = directoryRoles();

        List<Map.Entry<String, String>> assigned = database.sql("""
                        SELECT a.username, r.role FROM app_accounts a
                        JOIN role_assignments r ON r.account_id = a.id
                        """)
                .query((row, number) ->
                        Map.entry(row.getString("username"), row.getString("role")))
                .list();

        assertThat(assigned)
                .isNotEmpty()
                .allSatisfy(entry ->
                        assertThat(expected.get(entry.getKey())).isEqualTo(entry.getValue()));
    }

    @Test
    void leavesOneDirectoryUserWithoutAssignment() throws IOException {
        List<String> seeded = strings("SELECT username FROM app_accounts");

        assertThat(directoryRoles().keySet()).containsAll(seeded);
        assertThat(directoryRoles().keySet())
                .filteredOn(user -> !seeded.contains(user))
                .containsExactly("mtadmin04");
    }

    @Test
    void linksOnlyPatientsAndGivesThemNoFacility() {
        assertThat(count("""
                SELECT count(*) FROM role_assignments r
                LEFT JOIN patient_links p ON p.account_id = r.account_id
                LEFT JOIN facility_scopes f ON f.account_id = r.account_id
                WHERE (r.role = 'PATIENT' AND (p.account_id IS NULL OR f.account_id IS NOT NULL))
                   OR (r.role <> 'PATIENT' AND p.account_id IS NOT NULL)
                """))
                .isZero();
    }

    @Test
    void canRunAgainWithoutUndoingChanges() {
        String rolesOfSupervisor = """
                SELECT count(*) FROM role_assignments r JOIN app_accounts a ON a.id = r.account_id
                WHERE a.username = 'supervisor04'
                """;
        database.sql("""
                        DELETE FROM role_assignments WHERE account_id =
                            (SELECT id FROM app_accounts WHERE username = 'supervisor04')
                        """)
                .update();
        int accounts = count("SELECT count(*) FROM app_accounts");

        new ResourceDatabasePopulator(
                        new ClassPathResource("db/seed/R__seed_synthetic_accounts.sql"))
                .execute(dataSource);

        assertThat(count("SELECT count(*) FROM app_accounts")).isEqualTo(accounts);
        assertThat(count(rolesOfSupervisor)).isZero();
    }

    private static Map<String, String> directoryRoles() throws IOException {
        return Files.readAllLines(DIRECTORY_USERS).stream()
                .skip(1)
                .map(line -> line.split(","))
                .collect(Collectors.toMap(
                        fields -> fields[0], fields -> ROLE_OF_UNIT.get(fields[1])));
    }

    private List<String> strings(String sql) {
        return database.sql(sql).query(String.class).list();
    }

    private int count(String sql) {
        return database.sql(sql).query(Integer.class).single();
    }
}
