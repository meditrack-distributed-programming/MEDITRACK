package ec.edu.uce.meditrack.patients.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.patients.TestcontainersConfiguration;
import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/** The synthetic patients of the directory are loaded, and the table rejects what the registry does not allow. */
@SpringBootTest(properties =
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class PatientsSchemaTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PatientRepository patients;

    @Test
    void loadsTheFourSyntheticPatientsOfTheDirectory() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT patient_id, status FROM patients ORDER BY patient_id");

        assertThat(rows).extracting(row -> row.get("patient_id")).containsExactly(
                "PAT-SYN-0001", "PAT-SYN-0002", "PAT-SYN-0003", "PAT-SYN-0004");
        // patient04 is disabled in the directory, so its profile is inactive
        assertThat(rows).extracting(row -> row.get("status")).containsExactly(
                "ACTIVE", "ACTIVE", "ACTIVE", "INACTIVE");

        // The repository reads the same profile that the token of patient01 points to
        Patient daniela = patients.findById("PAT-SYN-0001").orElseThrow();
        assertThat(daniela.givenNames()).isEqualTo("Daniela");
        assertThat(daniela.surnames()).isEqualTo("Guerrero");
        assertThat(daniela.status()).isEqualTo(PatientStatus.ACTIVE);
        assertThat(patients.findById("PAT-SYN-9999")).isEmpty();
    }

    @Test
    void refusesAnUnknownStatusAndARepeatedIdentityCard() {
        assertRejected("PAT-TEST-0001", "9911111111", "ARCHIVED");
        // 9900000001 already belongs to PAT-SYN-0001
        assertRejected("PAT-TEST-0002", "9900000001", "ACTIVE");
    }

    private void assertRejected(String patientId, String nationalId, String status) {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO patients (patient_id, national_id, "
                        + "given_names, surnames, birth_date, sex, home_facility_id, status) "
                        + "VALUES (?, ?, 'Test', 'Patient', DATE '2000-01-01', 'FEMALE', 'center-a', ?)",
                patientId, nationalId, status))
                .as("insert of patient '%s'", patientId)
                .isInstanceOf(DataAccessException.class);
    }
}
