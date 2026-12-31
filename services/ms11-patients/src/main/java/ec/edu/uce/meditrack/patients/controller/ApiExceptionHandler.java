package ec.edu.uce.meditrack.patients.controller;

import ec.edu.uce.meditrack.patients.model.PatientAccessDeniedException;
import ec.edu.uce.meditrack.patients.model.PatientNotFoundException;
import ec.edu.uce.meditrack.patients.model.PatientStoreUnavailableException;
import ec.edu.uce.meditrack.patients.model.ProfileConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns failures into problem details (RFC 9457) that reveal nothing about the database. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(PatientNotFoundException.class)
    ProblemDetail patientNotFound(PatientNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Patient not found");
    }

    @ExceptionHandler(PatientAccessDeniedException.class)
    ProblemDetail accessDenied(PatientAccessDeniedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Not allowed for this patient");
    }

    @ExceptionHandler(ProfileConflictException.class)
    ProblemDetail profileConflict(ProfileConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The identity card or the patient id is already registered");
    }

    @ExceptionHandler(PatientStoreUnavailableException.class)
    ProblemDetail storeUnavailable(PatientStoreUnavailableException e) {
        // Only the type of the cause: its message can name the host or the user of the database
        log.atWarn()
                .addKeyValue("error", e.getCause().getClass().getSimpleName())
                .log("patient_store_unavailable");
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "Patient store unavailable");
    }
}
