package ec.edu.uce.meditrack.patients.repository;

import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientChanges;
import java.util.Optional;

/** Where the patient profiles are kept. Every method throws PatientStoreUnavailableException if the database fails. */
public interface PatientRepository {

    /** The profile of the patient with this id, or empty if the registry does not know the patient. */
    Optional<Patient> findById(String patientId);

    /** Applies the changes and returns the profile after them, or empty if the id does not exist. */
    Optional<Patient> update(String patientId, PatientChanges changes);
}
