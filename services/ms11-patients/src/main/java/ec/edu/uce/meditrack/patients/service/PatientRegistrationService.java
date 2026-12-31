package ec.edu.uce.meditrack.patients.service;

import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientAccessDeniedException;
import ec.edu.uce.meditrack.patients.model.ProfileConflictException;
import ec.edu.uce.meditrack.patients.repository.PatientRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * The steps of the registration Saga that MS-01 asks of the registry: create the profile of a new
 * patient and, as the compensation, remove it again. Both can be repeated safely, because MS-01
 * retries a call whose answer it did not receive. Only the profiles of self-registered patients
 * (ids PAT-REG-...) can be created or removed here; the synthetic patients are never touched.
 */
@Service
public class PatientRegistrationService {

    private static final String SELF_REGISTERED = "PAT-REG-";

    private final PatientRepository patients;

    PatientRegistrationService(PatientRepository patients) {
        this.patients = patients;
    }

    /**
     * Creates the profile.
     *
     * @return true if it was created now, false if the same profile already existed (a retry)
     * @throws ProfileConflictException if the identity card belongs to another patient or the id
     *     already has a profile with other data
     */
    public boolean create(Patient patient) {
        checkSelfRegistered(patient.patientId());
        Optional<Patient> existing = patients.findById(patient.patientId());
        if (existing.isPresent()) {
            if (existing.get().equals(patient)) {
                return false;
            }
            throw new ProfileConflictException();
        }
        patients.insert(patient);
        return true;
    }

    /**
     * Removes the profile; the compensation of a registration that failed.
     *
     * @return true if a profile was removed, false if there was none (a retry)
     */
    public boolean remove(String patientId) {
        checkSelfRegistered(patientId);
        return patients.delete(patientId);
    }

    private static void checkSelfRegistered(String patientId) {
        if (!patientId.startsWith(SELF_REGISTERED)) {
            throw new PatientAccessDeniedException();
        }
    }
}
