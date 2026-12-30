package ec.edu.uce.meditrack.patients.model;

import java.time.LocalDate;

/**
 * The administrative profile of a patient (form 053, section I). The patient id is the
 * {@code patient_id} claim that Keycloak writes in the token of the patient. Phone, e-mail and
 * address may be null. No clinical data is kept in this service.
 */
public record Patient(
        String patientId,
        String nationalId,
        String givenNames,
        String surnames,
        LocalDate birthDate,
        Sex sex,
        String phone,
        String email,
        String address,
        String homeFacilityId,
        PatientStatus status) {

    /** Only an active patient may be referred to another facility. */
    public boolean isActive() {
        return status == PatientStatus.ACTIVE;
    }
}
