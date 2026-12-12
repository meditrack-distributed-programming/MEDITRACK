package ec.edu.uce.meditrack.facilities.controller;

import ec.edu.uce.meditrack.facilities.model.FacilityAlreadyExistsException;
import ec.edu.uce.meditrack.facilities.model.FacilityNotFoundException;
import ec.edu.uce.meditrack.facilities.model.FacilityStoreUnavailableException;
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

    @ExceptionHandler(FacilityNotFoundException.class)
    ProblemDetail facilityNotFound(FacilityNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Facility not found");
    }

    @ExceptionHandler(FacilityAlreadyExistsException.class)
    ProblemDetail facilityAlreadyExists(FacilityAlreadyExistsException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Facility already exists");
    }

    @ExceptionHandler(FacilityStoreUnavailableException.class)
    ProblemDetail storeUnavailable(FacilityStoreUnavailableException e) {
        // Only the type of the cause: its message can name the host or the user of the database
        log.atWarn()
                .addKeyValue("error", e.getCause().getClass().getSimpleName())
                .log("facility_store_unavailable");
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "Facility store unavailable");
    }
}
