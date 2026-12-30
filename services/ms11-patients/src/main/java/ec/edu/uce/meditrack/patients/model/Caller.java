package ec.edu.uce.meditrack.patients.model;

import java.util.Set;

/**
 * The person who asks, as the Keycloak token describes them: their roles, and the patient id of a
 * patient or the facility id of a member of staff. The access rules of the registry live here, in
 * one place.
 */
public record Caller(Set<String> roles, String patientId, String facilityId) {

    public Caller {
        roles = Set.copyOf(roles);
    }

    /** A patient may ask only about themselves; anyone else may ask about any patient id. */
    public boolean mayAskAbout(String requestedPatientId) {
        return !roles.contains("PATIENT") || requestedPatientId.equals(patientId);
    }

    /**
     * ADMIN sees every profile, a patient sees their own, and a member of staff sees the patients
     * whose home facility is the facility where they work.
     */
    public boolean maySee(Patient patient) {
        if (roles.contains("ADMIN")) {
            return true;
        }
        if (roles.contains("PATIENT")) {
            return patient.patientId().equals(patientId);
        }
        return facilityId != null && facilityId.equals(patient.homeFacilityId());
    }
}
