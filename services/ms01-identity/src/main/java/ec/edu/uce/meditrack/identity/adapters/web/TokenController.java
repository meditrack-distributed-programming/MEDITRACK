package ec.edu.uce.meditrack.identity.adapters.web;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.ClientCredentials;
import ec.edu.uce.meditrack.identity.domain.InvalidClientException;
import ec.edu.uce.meditrack.identity.domain.InvalidScopeException;
import ec.edu.uce.meditrack.identity.domain.ServiceToken;
import ec.edu.uce.meditrack.identity.ports.in.IssueServiceTokenUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service tokens for machine clients (OAuth 2.0 client credentials). The client authenticates with
 * HTTP Basic or with fields of the form, never with parameters of the address.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Service tokens")
class TokenController {

    private static final Logger log = LoggerFactory.getLogger(TokenController.class);
    private static final Pattern LOGGABLE_CLIENT = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final IssueServiceTokenUseCase issueServiceToken;

    TokenController(IssueServiceTokenUseCase issueServiceToken) {
        this.issueServiceToken = issueServiceToken;
    }

    @Operation(
            summary = "Receive a service token",
            description = "For automations such as n8n. The token lasts 5 minutes and carries "
                    + "only the permissions of the client.")
    @ApiResponse(responseCode = "200", description = "Token issued")
    @ApiResponse(
            responseCode = "400",
            description = "invalid_request, unsupported_grant_type or invalid_scope",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(
            responseCode = "401",
            description = "invalid_client: unknown, disabled or wrong secret",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(
            responseCode = "503",
            description = "The database cannot answer",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            content = @Content(
                    mediaType = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                    schema = @Schema(implementation = ServiceTokenForm.class)))
    @PostMapping(
            path = "/token",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = {
                MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE
            })
    ResponseEntity<ServiceTokenResponse> token(
            @Parameter(hidden = true)
                    @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false)
                    String authorization,
            @RequestBody MultiValueMap<String, String> form) {
        String clientId = null;
        String result = "ERROR";
        try {
            String grantType = single(form, "grant_type");
            if (grantType == null) {
                throw new TokenRequestException("invalid_request", "grant_type is required");
            }
            if (!"client_credentials".equals(grantType)) {
                throw new TokenRequestException(
                        "unsupported_grant_type", "Only client_credentials is supported");
            }
            ClientCredentials credentials = credentials(authorization, form);
            clientId = credentials.clientId();
            ServiceToken issued = issueServiceToken.issue(credentials, scopes(form));
            result = "SUCCESS";
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    // A token must not stay in any cache
                    .cacheControl(CacheControl.noStore())
                    .body(new ServiceTokenResponse(
                            issued.token().value(),
                            "Bearer",
                            issued.token().lifetime().toSeconds(),
                            String.join(" ", new TreeSet<>(issued.scopes()))));
        } catch (InvalidClientException | InvalidScopeException e) {
            result = "REJECTED";
            throw e;
        } catch (TokenRequestException e) {
            result = "INVALID";
            throw e;
        } catch (AccountStoreUnavailableException e) {
            result = "UNAVAILABLE";
            throw e;
        } finally {
            logRequest(clientId, result);
        }
    }

    private static ClientCredentials credentials(
            String authorization, MultiValueMap<String, String> form) {
        String formId = single(form, "client_id");
        String formSecret = single(form, "client_secret");
        boolean basic = authorization != null
                && authorization.regionMatches(true, 0, "Basic ", 0, 6);
        if (basic && (formId != null || formSecret != null)) {
            throw new TokenRequestException(
                    "invalid_request", "Use only one way of client authentication");
        }
        if (basic) {
            return fromBasic(authorization.substring(6).trim());
        }
        if (formId == null || formSecret == null) {
            throw new InvalidClientException();
        }
        return new ClientCredentials(formId, formSecret);
    }

    private static ClientCredentials fromBasic(String encoded) {
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notBase64) {
            throw new InvalidClientException();
        }
        int separator = decoded.indexOf(':');
        if (separator < 1) {
            throw new InvalidClientException();
        }
        return new ClientCredentials(
                decoded.substring(0, separator), decoded.substring(separator + 1));
    }

    private static Set<String> scopes(MultiValueMap<String, String> form) {
        String scope = single(form, "scope");
        if (scope == null || scope.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(scope.trim().split("\\s+")).collect(Collectors.toSet());
    }

    /** The value of a field that may appear once at most. */
    private static String single(MultiValueMap<String, String> form, String name) {
        List<String> values = form.get(name);
        if (values == null || values.isEmpty()) {
            return null;
        }
        if (values.size() > 1) {
            throw new TokenRequestException("invalid_request", name + " appears more than once");
        }
        return values.getFirst();
    }

    private static void logRequest(String clientId, String result) {
        String safeClient = clientId != null && LOGGABLE_CLIENT.matcher(clientId).matches()
                ? clientId
                : "invalid";
        log.atInfo()
                .addKeyValue("event", "service_token_request")
                .addKeyValue("client_id", safeClient)
                .addKeyValue("result", result)
                .log("Service token request: {}", result);
    }
}
