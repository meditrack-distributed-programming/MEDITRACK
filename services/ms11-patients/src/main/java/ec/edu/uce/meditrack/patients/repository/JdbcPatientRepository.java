package ec.edu.uce.meditrack.patients.repository;

import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientChanges;
import ec.edu.uce.meditrack.patients.model.PatientStatus;
import ec.edu.uce.meditrack.patients.model.PatientStoreUnavailableException;
import ec.edu.uce.meditrack.patients.model.Sex;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation. Every value travels as a bind parameter, never inside the SQL text, so
 * an id sent by a client cannot change the query.
 */
@Repository
class JdbcPatientRepository implements PatientRepository {

    private static final String COLUMNS = "patient_id, national_id, given_names, surnames, "
            + "birth_date, sex, phone, email, address, home_facility_id, status";

    private static final RowMapper<Patient> PATIENT = (rs, row) -> new Patient(
            rs.getString("patient_id"),
            rs.getString("national_id"),
            rs.getString("given_names"),
            rs.getString("surnames"),
            rs.getObject("birth_date", LocalDate.class),
            Sex.valueOf(rs.getString("sex")),
            rs.getString("phone"),
            rs.getString("email"),
            rs.getString("address"),
            rs.getString("home_facility_id"),
            PatientStatus.valueOf(rs.getString("status")));

    private final JdbcClient jdbc;

    JdbcPatientRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Patient> findById(String patientId) {
        try {
            return jdbc.sql("SELECT " + COLUMNS + " FROM patients WHERE patient_id = :patientId")
                    .param("patientId", patientId)
                    .query(PATIENT)
                    .optional();
        } catch (DataAccessException e) {
            throw new PatientStoreUnavailableException(e);
        }
    }

    @Override
    public Optional<Patient> update(String patientId, PatientChanges changes) {
        // COALESCE keeps the current value of every field that was not sent (null)
        String status = changes.status() == null ? null : changes.status().name();
        try {
            return jdbc.sql("UPDATE patients SET "
                            + "phone = COALESCE(:phone, phone), "
                            + "email = COALESCE(:email, email), "
                            + "address = COALESCE(:address, address), "
                            + "status = COALESCE(:status, status), "
                            + "updated_at = now() "
                            + "WHERE patient_id = :patientId RETURNING " + COLUMNS)
                    .param("phone", changes.phone())
                    .param("email", changes.email())
                    .param("address", changes.address())
                    .param("status", status)
                    .param("patientId", patientId)
                    .query(PATIENT)
                    .optional();
        } catch (DataAccessException e) {
            throw new PatientStoreUnavailableException(e);
        }
    }
}
