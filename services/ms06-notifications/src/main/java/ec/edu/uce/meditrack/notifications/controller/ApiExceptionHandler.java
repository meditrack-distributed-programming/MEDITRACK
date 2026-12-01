package ec.edu.uce.meditrack.notifications.controller;

import ec.edu.uce.meditrack.notifications.model.IdempotencyKeyConflictException;
import ec.edu.uce.meditrack.notifications.model.NoticeNotFoundException;
import ec.edu.uce.meditrack.notifications.model.NoticeStoreUnavailableException;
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

    @ExceptionHandler(NoticeNotFoundException.class)
    ProblemDetail noticeNotFound(NoticeNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Notice not found");
    }

    @ExceptionHandler(IdempotencyKeyConflictException.class)
    ProblemDetail keyConflict(IdempotencyKeyConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT,
                "Idempotency-Key already used with a different request");
    }

    @ExceptionHandler(NoticeStoreUnavailableException.class)
    ProblemDetail storeUnavailable(NoticeStoreUnavailableException e) {
        // Only the type of the cause: its message can name the account or the table address
        log.atWarn()
                .addKeyValue("error", e.getCause().getClass().getSimpleName())
                .log("notice_store_unavailable");
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "Notice store unavailable");
    }
}
