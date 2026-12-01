package ec.edu.uce.meditrack.identity.adapters.web;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidClientException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.domain.InvalidRegistrationException;
import ec.edu.uce.meditrack.identity.domain.InvalidScopeException;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns failures into problem details (RFC 9457). The answers never say why a sign-in was refused or
 * what is broken inside the service.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ProblemDetail> refused() {
        return problem(HttpStatus.UNAUTHORIZED, "Invalid credentials");
    }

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

    @ExceptionHandler(InvalidClientException.class)
    ResponseEntity<ProblemDetail> clientRefused() {
        ProblemDetail body = oauth(HttpStatus.UNAUTHORIZED, "invalid_client", "Invalid client");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"meditrack-ms01\"")
                .body(body);
    }

    @ExceptionHandler(InvalidScopeException.class)
    ResponseEntity<ProblemDetail> scopeRefused() {
        return ResponseEntity.badRequest()
                .body(oauth(HttpStatus.BAD_REQUEST, "invalid_scope", "Invalid scope"));
    }

    @ExceptionHandler(TokenRequestException.class)
    ResponseEntity<ProblemDetail> badTokenRequest(TokenRequestException failure) {
        return ResponseEntity.badRequest()
                .body(oauth(HttpStatus.BAD_REQUEST, failure.error(), failure.getMessage()));
    }

    /** Problem details that also carry the error code of OAuth 2.0. */
    private static ProblemDetail oauth(HttpStatus status, String error, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setProperty("error", error);
        return body;
    }

    @ExceptionHandler({DirectoryUnavailableException.class, AccountStoreUnavailableException.class})
    ResponseEntity<ProblemDetail> unavailable(RuntimeException failure) {
        log.error("A dependency of the sign-in is unavailable", failure);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Sign-in is temporarily unavailable");
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status)
                .body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
