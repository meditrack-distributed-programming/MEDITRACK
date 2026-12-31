package ec.edu.uce.meditrack.identity.adapters.web;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidRegistrationException;
import ec.edu.uce.meditrack.identity.domain.InvalidVerificationException;
import ec.edu.uce.meditrack.identity.domain.NationalIdTakenException;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.PatientRegistryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import ec.edu.uce.meditrack.identity.ports.in.RegisterPatientUseCase;
import ec.edu.uce.meditrack.identity.ports.in.VerifyEmailUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Self-registration of patients and the verification link of their email. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Registration")
class RegistrationController {

    private static final Logger log = LoggerFactory.getLogger(RegistrationController.class);
    private static final Pattern LOGGABLE_USERNAME = Pattern.compile("[a-z][a-z0-9._-]{2,19}");

    private final RegisterPatientUseCase register;
    private final VerifyEmailUseCase verify;

    RegistrationController(RegisterPatientUseCase register, VerifyEmailUseCase verify) {
        this.register = register;
        this.verify = verify;
    }

    @Operation(
            summary = "Register a patient account",
            description = "Runs the registration Saga (US-63): creates the account in Active "
                    + "Directory, the patient profile in MS-11 and a pending MediTrack account "
                    + "with the PATIENT role, and sends a verification link to the email. If a "
                    + "step fails, the steps already done are undone. The account can sign in "
                    + "only after the link is opened.")
    @ApiResponse(responseCode = "201", description = "Registered; the verification email is sent")
    @ApiResponse(responseCode = "400",
            description = "Invalid field, or a password refused by the password policy",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409",
            description = "Username not available, or the identity card is already registered",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503",
            description = "The directory, the patient registry or the database cannot answer",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(
            path = "/register",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
    ResponseEntity<RegisterResponse> register(@RequestBody RegisterRequest request) {
        String result = "ERROR";
        try {
            PatientRegistration registration = new PatientRegistration(
                    request.username(), request.password(), request.email(),
                    request.givenName(), request.familyName(), request.nationalId(),
                    birthDate(request.birthDate()), request.sex(), request.homeFacilityId());
            register.register(registration);
            result = "SUCCESS";
            return ResponseEntity.status(HttpStatus.CREATED).body(new RegisterResponse(
                    registration.username(), "PENDING_VERIFICATION",
                    "Check your email to activate the account"));
        } catch (InvalidRegistrationException | WeakPasswordException e) {
            result = "INVALID";
            throw e;
        } catch (UsernameTakenException | NationalIdTakenException e) {
            result = "TAKEN";
            throw e;
        } catch (DirectoryUnavailableException | PatientRegistryUnavailableException
                | AccountStoreUnavailableException e) {
            result = "UNAVAILABLE";
            throw e;
        } finally {
            log.atInfo()
                    .addKeyValue("event", "registration_attempt")
                    .addKeyValue("username", loggable(request.username()))
                    .addKeyValue("result", result)
                    .log("Registration attempt: {}", result);
        }
    }

    @Operation(
            summary = "Open the verification link",
            description = "Activates the account of the link. The link works once and expires "
                    + "after 24 hours. Answers a short HTML page, because it is opened from an "
                    + "email.")
    @ApiResponse(responseCode = "200", description = "Account activated")
    @ApiResponse(responseCode = "400", description = "Unknown, expired or used link")
    @GetMapping(path = "/verify", produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> verify(@RequestParam(required = false) String token) {
        String result = "ACTIVATED";
        try {
            verify.verify(token);
            return page(HttpStatus.OK, "Your MediTrack account is active",
                    "You can now sign in with your username and password.");
        } catch (InvalidVerificationException e) {
            result = "INVALID";
            return page(HttpStatus.BAD_REQUEST, "This link is not valid",
                    "It may have expired or been used already.");
        } finally {
            log.atInfo()
                    .addKeyValue("event", "email_verification")
                    .addKeyValue("result", result)
                    .log("Email verification: {}", result);
        }
    }

    private static ResponseEntity<String> page(HttpStatus status, String title, String text) {
        String html = "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<title>MediTrack</title></head><body style=\"font-family:sans-serif;"
                + "max-width:32rem;margin:4rem auto;padding:0 1rem\"><h1>" + title + "</h1><p>"
                + text + "</p></body></html>";
        return ResponseEntity.status(status)
                .contentType(MediaType.TEXT_HTML)
                .cacheControl(CacheControl.noStore())
                // The address holds the token: it must not be sent to other sites
                .header("Referrer-Policy", "no-referrer")
                .body(html);
    }

    /** A date like 1990-03-14; anything else is a mistake in the form. */
    private static LocalDate birthDate(String value) {
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new InvalidRegistrationException("birth date must be a date like 1990-03-14");
        }
    }

    private static String loggable(String username) {
        return username != null && LOGGABLE_USERNAME.matcher(username).matches()
                ? username
                : "invalid";
    }
}
