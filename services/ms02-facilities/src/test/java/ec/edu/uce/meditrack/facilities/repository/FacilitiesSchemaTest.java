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
    void refusesADuplicatedId() {
        assertRejected("hospital-b", "Another", "network-north", "PRIMARY");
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
