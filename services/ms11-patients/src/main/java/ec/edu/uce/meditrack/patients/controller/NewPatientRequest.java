package ec.edu.uce.meditrack.patients.controller;

import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientStatus;
import ec.edu.uce.meditrack.patients.model.Sex;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Body of PUT /internal/v1/patients/{patientId} (schema NewPatientRequest of openapi.yaml): the data
 * that a person gives when registering. The rules are the same checks as the table. A new profile
 * is always ACTIVE and has no phone or address yet.
 */
record NewPatientRequest(
        @NotNull @Pattern(regexp = "[0-9]{10}") String nationalId,
        @NotBlank @Size(max = 80) String givenNames,
        @NotBlank @Size(max = 80) String surnames,
        @NotNull @PastOrPresent LocalDate birthDate,
        @NotNull Sex sex,
        @NotNull @Size(max = 254) @Pattern(regexp = "[^@\\s]+@[^@\\s]+") String email,
        @NotBlank @Size(max = 40) String homeFacilityId) {

    Patient toModel(String patientId) {
        return new Patient(patientId, nationalId, givenNames.strip(), surnames.strip(), birthDate,
                sex, null, email, null, homeFacilityId, PatientStatus.ACTIVE);
    }
}
