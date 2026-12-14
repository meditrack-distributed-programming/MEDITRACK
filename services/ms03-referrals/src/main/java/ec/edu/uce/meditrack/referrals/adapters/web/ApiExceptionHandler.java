package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException;
import ec.edu.uce.meditrack.referrals.domain.DestinationNotAvailableException;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.InvalidTransitionException;
import ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogUnavailableException;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralConflictException;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralStoreUnavailableException;
import ec.edu.uce.meditrack.referrals.query.ReadModelUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns failures into problem details (RFC 9457), the same format as MS-02 and MS-06. The messages
 * of the domain are written for people and safe to show; the unavailable errors reveal nothing
 * about the database or the other service.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(InvalidReferralException.class)
    ProblemDetail invalid(InvalidReferralException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(DestinationNotAvailableException.class)
    ProblemDetail destinationNotAvailable(DestinationNotAvailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(ReferralNotFoundException.class)
    ProblemDetail notFound(ReferralNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(ActionNotAllowedException.class)
    ProblemDetail notAllowed(ActionNotAllowedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    @ExceptionHandler(InvalidTransitionException.class)
    ProblemDetail wrongStatus(InvalidTransitionException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(ReferralConflictException.class)
    ProblemDetail changedAtTheSameTime(ReferralConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(FacilityCatalogUnavailableException.class)
    ProblemDetail catalogUnavailable(FacilityCatalogUnavailableException e) {
        // Only the type of the cause: its message can name the address of the other service
        log.atWarn()
                .addKeyValue("error", e.getCause() == null
                        ? "none" : e.getCause().getClass().getSimpleName())
                .log("facility_catalog_unavailable");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "The catalog of facilities does not answer. The referral was not sent");
        problem.setProperty("code", "FACILITY_CATALOG_UNAVAILABLE");
        return problem;
    }

    @ExceptionHandler(ReferralStoreUnavailableException.class)
    ProblemDetail storeUnavailable(ReferralStoreUnavailableException e) {
        log.atWarn()
                .addKeyValue("error", e.getCause().getClass().getSimpleName())
                .log("referral_store_unavailable");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "Referral store unavailable");
        problem.setProperty("code", "REFERRAL_STORE_UNAVAILABLE");
        return problem;
    }

    @ExceptionHandler(ReadModelUnavailableException.class)
    ProblemDetail readModelUnavailable(ReadModelUnavailableException e) {
        // Only the type of the cause: its message can name the address of OpenSearch
        log.atWarn()
                .addKeyValue("error", e.getCause() == null
                        ? "none" : e.getCause().getClass().getSimpleName())
                .log("read_model_unavailable");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "The referrals cannot be read now. Try again in a moment");
        problem.setProperty("code", "READ_MODEL_UNAVAILABLE");
        return problem;
    }
}
