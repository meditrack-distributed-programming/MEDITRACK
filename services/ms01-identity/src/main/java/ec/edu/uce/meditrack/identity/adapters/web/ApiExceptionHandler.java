package ec.edu.uce.meditrack.identity.adapters.web;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidRegistrationException;
import ec.edu.uce.meditrack.identity.domain.NationalIdTakenException;
import ec.edu.uce.meditrack.identity.domain.PatientRegistryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns failures into problem details (RFC 9457). The answers never say what is broken inside the
 * service.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(InvalidRegistrationException.class)
    ResponseEntity<ProblemDetail> invalidRegistration(InvalidRegistrationException failure) {
        return problem(HttpStatus.BAD_REQUEST, failure.getMessage());
    }

    @ExceptionHandler(WeakPasswordException.class)
    ResponseEntity<ProblemDetail> weakPassword() {
        return problem(HttpStatus.BAD_REQUEST, "The password does not meet the password policy");
    }

    @ExceptionHandler(UsernameTakenException.class)
    ResponseEntity<ProblemDetail> usernameTaken() {
        return problem(HttpStatus.CONFLICT, "Username not available");
    }

    /** The web client shows it on the field of the identity card ("identity card" in the text). */
    @ExceptionHandler(NationalIdTakenException.class)
    ResponseEntity<ProblemDetail> nationalIdTaken() {
        return problem(HttpStatus.CONFLICT, "The identity card is already registered");
    }

    @ExceptionHandler({DirectoryUnavailableException.class, PatientRegistryUnavailableException.class,
            AccountStoreUnavailableException.class})
    ResponseEntity<ProblemDetail> unavailable(RuntimeException failure) {
        log.error("A dependency of the registration is unavailable", failure);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Registration is temporarily unavailable");
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status)
                .body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
