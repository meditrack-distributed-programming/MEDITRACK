package ec.edu.uce.meditrack.audit.controller;

import ec.edu.uce.meditrack.audit.model.AuditStoreUnavailableException;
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

    @ExceptionHandler(AuditStoreUnavailableException.class)
    ProblemDetail storeUnavailable(AuditStoreUnavailableException e) {
        // Only the type of the cause: its message can name the host or the user of the database
        log.atWarn()
                .addKeyValue("error", e.getCause().getClass().getSimpleName())
                .log("audit_store_unavailable");
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Audit store unavailable");
    }
}
