package ec.edu.uce.meditrack.patients.controller;

import ec.edu.uce.meditrack.patients.model.Patient;

/** The profile as the API shows it (schema Patient of openapi.yaml). Dates use ISO 8601. */
record PatientResponse(
        String patientId,
        String nationalId,
        String givenNames,
        String surnames,
        String birthDate,
        String sex,
        String phone,
        String email,
        String address,
        String homeFacilityId,
        String status) {

    static PatientResponse from(Patient patient) {
        return new PatientResponse(
                patient.patientId(),
                patient.nationalId(),
                patient.givenNames(),
                patient.surnames(),
                patient.birthDate().toString(),
                patient.sex().name(),
                patient.phone(),
                patient.email(),
                patient.address(),
                patient.homeFacilityId(),
                patient.status().name());
    }
}
