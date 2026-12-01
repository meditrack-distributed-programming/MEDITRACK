package ec.edu.uce.meditrack.identity.adapters.web;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.ports.in.SignInUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sign-in with an Active Directory account. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
class LoginController {

    private static final Logger log = LoggerFactory.getLogger(LoginController.class);
    // Anything else is not logged: it could be a password typed in the wrong field
    private static final Pattern LOGGABLE_USERNAME = Pattern.compile("[A-Za-z0-9._-]{1,20}");

    private final SignInUseCase signIn;

    LoginController(SignInUseCase signIn) {
        this.signIn = signIn;
    }

    @Operation(
            summary = "Sign in and receive an access token",
            description = "Checks the credentials in Active Directory and returns an RS256 token "
                    + "with the MediTrack roles of the account.")
    @ApiResponse(responseCode = "200", description = "Signed in")
    @ApiResponse(
            responseCode = "400",
            description = "The body is not valid JSON",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(
            responseCode = "401",
            description = "Wrong credentials, disabled account or account without MediTrack roles",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(
            responseCode = "503",
            description = "The directory or the database cannot answer",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(
            path = "/login",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {
                MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE
            })
    ResponseEntity<LoginResponse> login(@RequestBody LoginRequest request) {
        String result = "ERROR";
        try {
            AccessToken token =
                    signIn.signIn(new Credentials(request.username(), request.password()));
            result = "SUCCESS";
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    // A token must not stay in any cache
                    .cacheControl(CacheControl.noStore())
                    .body(new LoginResponse(
                            token.value(), "Bearer", token.lifetime().toSeconds()));
        } catch (InvalidCredentialsException e) {
            result = "REJECTED";
            throw e;
        } catch (DirectoryUnavailableException | AccountStoreUnavailableException e) {
            result = "UNAVAILABLE";
            throw e;
        } finally {
            logAttempt(request.username(), result);
        }
    }

    private static void logAttempt(String username, String result) {
        String safeUsername = username != null && LOGGABLE_USERNAME.matcher(username).matches()
                ? username
                : "invalid";
        log.atInfo()
                .addKeyValue("event", "login_attempt")
                .addKeyValue("username", safeUsername)
                .addKeyValue("result", result)
                .log("Login attempt: {}", result);
    }
}
