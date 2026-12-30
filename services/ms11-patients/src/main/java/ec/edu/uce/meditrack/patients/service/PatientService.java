package ec.edu.uce.meditrack.patients.service;

import ec.edu.uce.meditrack.patients.model.Caller;
import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientAccessDeniedException;
import ec.edu.uce.meditrack.patients.model.PatientChanges;
import ec.edu.uce.meditrack.patients.model.PatientNotFoundException;
import ec.edu.uce.meditrack.patients.repository.PatientRepository;
import org.springframework.stereotype.Service;

/**
 * Rules of the registry. Who may see or change a profile is decided by {@link Caller}; a patient is
 * eligible for a referral only while the profile is ACTIVE.
 */
@Service
public class PatientService {

    private final PatientRepository patients;

    PatientService(PatientRepository patients) {
        this.patients = patients;
    }

    /** The profile, if the caller may see it. */
    public Patient get(String patientId, Caller caller) {
        // A patient who asks for another id gets 403 whether that patient exists or not
        if (!caller.mayAskAbout(patientId)) {
            throw new PatientAccessDeniedException();
        }
        Patient patient = find(patientId);
        if (!caller.maySee(patient)) {
            throw new PatientAccessDeniedException();
        }
        return patient;
    }

    /**
     * Whether the patient may be referred. Staff of any facility may ask, because a patient can be
     * seen and referred from a facility that is not their home facility; the answer reveals only
     * yes or no.
     */
    public boolean isEligible(String patientId, Caller caller) {
        if (!caller.mayAskAbout(patientId)) {
            throw new PatientAccessDeniedException();
        }
        return find(patientId).isActive();
    }

    /** Changes the contact data or the status. Security lets only coordinators and ADMIN get here. */
    public Patient change(String patientId, PatientChanges changes, Caller caller) {
        if (!caller.maySee(find(patientId))) {
            throw new PatientAccessDeniedException();
        }
        return patients.update(patientId, changes).orElseThrow(PatientNotFoundException::new);
    }

    private Patient find(String patientId) {
        return patients.findById(patientId).orElseThrow(PatientNotFoundException::new);
    }
}
