package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.ports.out.PatientRegistryPort;
import java.util.HashMap;
import java.util.Map;

/** The patient registry (MS-11) kept in memory: the profiles by patient id. */
class FakePatientRegistry implements PatientRegistryPort {

    final Map<String, PatientRegistration> profiles = new HashMap<>();
    RuntimeException failure;
    /** MS-11 creates the profile, but its answer does not arrive in time (a timeout). */
    boolean createsBeforeFailing;

    @Override
    public void createProfile(String patientId, PatientRegistration registration) {
        if (createsBeforeFailing) {
            profiles.put(patientId, registration);
        }
        if (failure != null) {
            throw failure;
        }
        profiles.put(patientId, registration);
    }

    @Override
    public void removeProfile(String patientId) {
        if (failure != null) {
            throw failure;
        }
        profiles.remove(patientId);
    }
}
