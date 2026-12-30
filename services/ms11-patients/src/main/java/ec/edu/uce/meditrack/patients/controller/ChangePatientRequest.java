package ec.edu.uce.meditrack.patients.controller;

import ec.edu.uce.meditrack.patients.model.PatientChanges;
import ec.edu.uce.meditrack.patients.model.PatientStatus;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of PATCH /api/v1/patients/{patientId} (schema ChangePatientRequest of openapi.yaml). Every
 * field is optional; a field that is not sent is not changed. Any other field, such as the identity
 * card, is rejected. The rules are the same checks as the table.
 */
record ChangePatientRequest(
        @Pattern(regexp = "[0-9]{7,15}") String phone,
        @Size(max = 254) @Pattern(regexp = "[^@\\s]+@[^@\\s]+") String email,
        @Size(max = 200) @Pattern(regexp = ".*\\S.*") String address,
        PatientStatus status) {

    PatientChanges toModel() {
        return new PatientChanges(phone, email, address, status);
    }
}
