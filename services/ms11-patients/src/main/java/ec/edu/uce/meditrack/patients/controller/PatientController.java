package ec.edu.uce.meditrack.patients.controller;

import ec.edu.uce.meditrack.patients.model.Caller;
import ec.edu.uce.meditrack.patients.model.Patient;
import ec.edu.uce.meditrack.patients.model.PatientChanges;
import ec.edu.uce.meditrack.patients.model.PatientNotFoundException;
import ec.edu.uce.meditrack.patients.service.PatientService;
import jakarta.validation.Valid;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * REST API of the registry (openapi.yaml). SecurityConfig decides which roles reach each operation;
 * the service decides which patients each person may see.
 */
@RestController
@RequestMapping("/api/v1/patients")
class PatientController {

    private static final Logger log = LoggerFactory.getLogger(PatientController.class);
    private static final Pattern PATIENT_ID = Pattern.compile("PAT-[A-Z0-9]+(-[A-Z0-9]+)*");

    private final PatientService patients;

    PatientController(PatientService patients) {
        this.patients = patients;
    }

    @GetMapping(path = "/{patientId}", produces = "application/json")
    PatientResponse get(@AuthenticationPrincipal Jwt token, @PathVariable String patientId) {
        checkFormat(patientId);
        return PatientResponse.from(patients.get(patientId, callerOf(token)));
    }

    @GetMapping(path = "/{patientId}/eligibility", produces = "application/json")
    EligibilityResponse eligibility(@AuthenticationPrincipal Jwt token, @PathVariable String patientId) {
        checkFormat(patientId);
        return new EligibilityResponse(patientId, patients.isEligible(patientId, callerOf(token)));
    }

    @PatchMapping(path = "/{patientId}", consumes = "application/json", produces = "application/json")
    PatientResponse change(
            @AuthenticationPrincipal Jwt token,
            @PathVariable String patientId,
            @Valid @RequestBody ChangePatientRequest request) {
        checkFormat(patientId);
        PatientChanges changes = request.toModel();
        if (changes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one field must be sent");
        }
        Patient changed = patients.change(patientId, changes, callerOf(token));
        // Who changed which profile, never the new values: they are personal data
        log.atInfo()
                .addKeyValue("patientId", patientId)
                .addKeyValue("actor", token.getSubject())
                .log("patient_changed");
        return PatientResponse.from(changed);
    }

    /** An id that cannot exist is answered like an unknown one, without reaching the database. */
    private static void checkFormat(String patientId) {
        if (patientId.length() > 40 || !PATIENT_ID.matcher(patientId).matches()) {
            throw new PatientNotFoundException();
        }
    }

    private static Caller callerOf(Jwt token) {
        List<String> roles = token.getClaimAsStringList("roles");
        return new Caller(
                roles == null ? new HashSet<>() : new HashSet<>(roles),
                token.getClaimAsString("patient_id"),
                token.getClaimAsString("facility_id"));
    }
}
