package ec.edu.uce.meditrack.facilities.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.facilities.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/** The database rejects what the contract does not allow, and the synthetic catalog is loaded. */
@SpringBootTest(properties =
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class FacilitiesSchemaTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void loadsTheSyntheticCatalogWithTwoNetworks() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, network_id, active FROM facilities ORDER BY id");

        assertThat(rows).extracting(row -> row.get("id"))
                .containsExactly("center-a", "clinic-d", "hospital-b", "hospital-c");
        assertThat(rows).extracting(row -> row.get("network_id")).containsOnly(
                "network-north", "network-south");
        assertThat(rows).extracting(row -> row.get("active")).containsOnly(true);
    }

    @Test
    void theSeedDoesNotOverwriteWhatAnAdministratorChanged() {
        jdbc.update("UPDATE facilities SET name = 'Renamed' WHERE id = 'clinic-d'");

        jdbc.update("INSERT INTO facilities (id, name, network_id, care_level, "
                + "traumatology_enabled) VALUES ('clinic-d', 'Seed again', 'n', 'PRIMARY', false) "
                + "ON CONFLICT (id) DO NOTHING");

        assertThat(jdbc.queryForObject(
                "SELECT name FROM facilities WHERE id = 'clinic-d'", String.class))
                .isEqualTo("Renamed");
        jdbc.update("UPDATE facilities SET name = 'Clinic D' WHERE id = 'clinic-d'");
    }

    @Test
    void refusesAnIdThatIsNotACode() {
        for (String id : List.of("Hospital-B", "hospital_b", "hospital b", "-ab", "ab", "a--b")) {
            assertRejected(id, "Name", "network-north", "PRIMARY");
        }
    }

    @Test
    void refusesABlankNameOrNetwork() {
        assertRejected("clinic-x", "   ", "network-north", "PRIMARY");
        assertRejected("clinic-x", "Clinic X", "", "PRIMARY");
    }

    @Test
    void refusesAnUnknownCareLevel() {
        assertRejected("clinic-x", "Clinic X", "network-north", "QUATERNARY");
    }

    @Test
    void refusesADuplicatedId() {
        assertRejected("hospital-b", "Another", "network-north", "PRIMARY");
    }

    @Test
    void aNewFacilityIsActiveByDefault() {
        jdbc.update("INSERT INTO facilities (id, name, network_id, care_level, "
                + "traumatology_enabled) VALUES ('clinic-new', 'New', 'network-north', "
                + "'PRIMARY', false)");

        assertThat(jdbc.queryForObject(
                "SELECT active FROM facilities WHERE id = 'clinic-new'", Boolean.class)).isTrue();
        jdbc.update("DELETE FROM facilities WHERE id = 'clinic-new'");
    }

    @Test
    void everyStatementHasATimeLimit() {
        assertThat(jdbc.queryForObject("SHOW statement_timeout", String.class)).isEqualTo("5s");
    }

    private void assertRejected(String id, String name, String network, String careLevel) {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO facilities (id, name, network_id, "
                + "care_level, traumatology_enabled) VALUES (?, ?, ?, ?, false)",
                id, name, network, careLevel))
                .as("insert of id '%s'", id)
                .isInstanceOf(DataAccessException.class);
    }
}
