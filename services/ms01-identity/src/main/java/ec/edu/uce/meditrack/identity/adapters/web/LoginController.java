package ec.edu.uce.meditrack.identity.adapters.web;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.domain.SessionTokens;
import ec.edu.uce.meditrack.identity.ports.in.SessionUseCase;
import ec.edu.uce.meditrack.identity.ports.in.SignInUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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

    // Only the browser sends it, only to /api/v1/auth, and JavaScript can never read it
    private static final String SESSION_COOKIE = "meditrack_session";
    private static final String COOKIE_PATH = "/api/v1/auth";

    // Desktop and mobile cannot use the cookie: they keep the session token in the secure
    // storage of the device and send it in the body
    static final String CLIENT_HEADER = "X-MediTrack-Client";

    private final SignInUseCase signIn;
    private final SessionUseCase sessions;
    private final Duration sessionLifetime;
    private final String cookieSameSite;

    LoginController(SignInUseCase signIn, SessionUseCase sessions,
            @Value("${meditrack.session.max-lifetime:8h}") Duration sessionLifetime,
            // None only where the website and the API are different sites (AWS: S3 and API Gateway)
            @Value("${meditrack.session.cookie-same-site:Strict}") String cookieSameSite) {
        this.signIn = signIn;
        this.sessions = sessions;
        this.sessionLifetime = sessionLifetime;
        this.cookieSameSite = cookieSameSite;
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
    ResponseEntity<LoginResponse> login(@RequestBody LoginRequest request,
            @RequestHeader(name = CLIENT_HEADER, required = false) String client) {
        String result = "ERROR";
        try {
            AccessToken token =
                    signIn.signIn(new Credentials(request.username(), request.password()));
            String refreshToken = sessions.start(request.username());
            result = "SUCCESS";
            return tokenResponse(token, request.username().toLowerCase(Locale.ROOT),
                    refreshToken, isNative(client));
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

    @Operation(
            summary = "Renew the access token with the session cookie",
            description = "Exchanges the session cookie for a new access token and a new cookie. "
                    + "Used by the web client after a page reload and before the token expires. "
                    + "Native clients send the header X-MediTrack-Client: native and the session "
                    + "token in the body, and get the new one in the body.")
    @ApiResponse(responseCode = "200", description = "Session renewed")
    @ApiResponse(
            responseCode = "401",
            description = "No session, or the session expired or was closed",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(path = "/refresh", produces = {
        MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE
    })
    ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = SESSION_COOKIE, required = false) String cookie,
            @RequestHeader(name = CLIENT_HEADER, required = false) String client,
            @RequestBody(required = false) SessionRequest body) {
        boolean nativeClient = isNative(client);
        String refreshToken = sessionToken(nativeClient, cookie, body);
        if (refreshToken == null) {
            throw new InvalidCredentialsException();
        }
        SessionTokens renewed = sessions.refresh(refreshToken);
        return tokenResponse(renewed.accessToken(), renewed.username(),
                renewed.refreshToken(), nativeClient);
    }

    @Operation(summary = "Sign out", description = "Closes the session and deletes its cookie.")
    @ApiResponse(responseCode = "204", description = "Signed out")
    @PostMapping("/logout")
    ResponseEntity<Void> logout(
            @CookieValue(name = SESSION_COOKIE, required = false) String cookie,
            @RequestHeader(name = CLIENT_HEADER, required = false) String client,
            @RequestBody(required = false) SessionRequest body) {
        String refreshToken = sessionToken(isNative(client), cookie, body);
        if (refreshToken != null) {
            sessions.end(refreshToken);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, sessionCookie("", Duration.ZERO).toString())
                .build();
    }

    private ResponseEntity<LoginResponse> tokenResponse(
            AccessToken token, String username, String refreshToken, boolean nativeClient) {
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                // A token must not stay in any cache
                .cacheControl(CacheControl.noStore());
        if (!nativeClient) {
            response.header(HttpHeaders.SET_COOKIE,
                    sessionCookie(refreshToken, sessionLifetime).toString());
        }
        return response.body(new LoginResponse(token.value(), "Bearer",
                token.lifetime().toSeconds(), username, nativeClient ? refreshToken : null));
    }

    private static boolean isNative(String client) {
        return "native".equalsIgnoreCase(client);
    }

    // A native client may only use the body and the web client only the cookie, so a script on
    // the web page can never get the cookie value back in a JSON body
    private static String sessionToken(boolean nativeClient, String cookie, SessionRequest body) {
        if (!nativeClient) {
            return cookie;
        }
        return body == null ? null : body.refreshToken();
    }

    private ResponseCookie sessionCookie(String value, Duration maxAge) {
        return ResponseCookie.from(SESSION_COOKIE, value)
                .httpOnly(true)
                .secure(true)
                .sameSite(cookieSameSite)
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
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
