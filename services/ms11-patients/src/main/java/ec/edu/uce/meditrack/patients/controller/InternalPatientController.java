package ec.edu.uce.meditrack.patients.controller;

import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientNotFoundException;
import ec.edu.uce.meditrack.patients.service.PatientRegistrationService;
import jakarta.validation.Valid;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal API that MS-01 calls during the registration Saga (openapi.yaml, tag Internal). It is
 * reached only inside the network, with the service token of MS-01 (SecurityConfig); API Gateway
 * does not publish it. Each step is logged with the correlation id that MS-01 sends, so one
 * registration can be followed across both services.
 */
@RestController
@RequestMapping("/internal/v1/patients")
class InternalPatientController {

    private static final Logger log = LoggerFactory.getLogger(InternalPatientController.class);
    private static final Pattern PATIENT_ID = Pattern.compile("PAT-[A-Z0-9]+(-[A-Z0-9]+)*");

    private final PatientRegistrationService registrations;

    InternalPatientController(PatientRegistrationService registrations) {
        this.registrations = registrations;
    }

    /** Step of the Saga: 201 when the profile is created, 200 when the same profile already exists. */
    @PutMapping(path = "/{patientId}", consumes = "application/json", produces = "application/json")
    ResponseEntity<PatientResponse> create(
            @PathVariable String patientId, @Valid @RequestBody NewPatientRequest request) {
        checkFormat(patientId);
        Patient patient = request.toModel(patientId);
        boolean created = registrations.create(patient);
        // The id only, never the personal data of the profile
        log.atInfo()
                .addKeyValue("saga_step", created ? "profile_created" : "profile_already_created")
                .addKeyValue("patientId", patientId)
                .log("registration_saga");
        return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK)
                .body(PatientResponse.from(patient));
    }

    /** Compensation of the Saga: 204 whether the profile existed or not, so it can be repeated. */
    @DeleteMapping("/{patientId}")
    ResponseEntity<Void> remove(@PathVariable String patientId) {
        checkFormat(patientId);
        boolean removed = registrations.remove(patientId);
        log.atInfo()
                .addKeyValue("saga_step", removed ? "profile_removed" : "profile_already_removed")
                .addKeyValue("patientId", patientId)
                .log("registration_saga");
        return ResponseEntity.noContent().build();
    }

    private static void checkFormat(String patientId) {
        if (patientId.length() > 40 || !PATIENT_ID.matcher(patientId).matches()) {
            throw new PatientNotFoundException();
        }
    }
}
