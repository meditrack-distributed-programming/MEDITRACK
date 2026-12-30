package ec.edu.uce.meditrack.patients.repository;

import ec.edu.uce.meditrack.patients.model.Patient;
import java.util.Optional;

/** Where the patient profiles are kept. Every method throws PatientStoreUnavailableException if the database fails. */
public interface PatientRepository {

    /** The profile of the patient with this id, or empty if the registry does not know the patient. */
    Optional<Patient> findById(String patientId);
}
