package ec.edu.uce.meditrack.notifications.controller;

import ec.edu.uce.meditrack.notifications.model.CreatedNotice;
import ec.edu.uce.meditrack.notifications.model.NewNotice;
import ec.edu.uce.meditrack.notifications.service.NoticeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Creation of notices by automations such as n8n, with a Keycloak service token that carries the
 * {@code notifications:create} scope. This path is for calls inside the network and must not be
 * published through the API Gateway.
 */
@RestController
@RequestMapping("/internal/v1/notices")
@Tag(name = "Internal", description = "Creation of notices by automations")
@SecurityRequirement(name = "bearerAuth")
class InternalNoticeController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String REPLAYED = "Idempotent-Replayed";

    private static final Logger log = LoggerFactory.getLogger(InternalNoticeController.class);
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9:._-]{0,127}");
    private static final Pattern RECIPIENT = Pattern.compile("[A-Za-z0-9][A-Za-z0-9:._-]{0,127}");
    private static final Pattern TYPE = Pattern.compile("[A-Z][A-Z0-9_]{0,31}");
    private static final int MAX_TITLE = 120;
    private static final int MAX_MESSAGE = 2000;

    private final NoticeService notices;

    InternalNoticeController(NoticeService notices) {
        this.notices = notices;
    }

    @Operation(
            summary = "Create a notice once",
            description = "Repeating a request with the same Idempotency-Key and content returns "
                    + "the first notice and creates nothing; the header Idempotent-Replayed is then "
                    + "true. The key is unique per recipient.")
    @ApiResponse(responseCode = "201", description = "The notice, new or from the first request")
    @ApiResponse(responseCode = "400", description = "Missing key or invalid field", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "403", description = "Token without notifications:create",
            content = {})
    @ApiResponse(responseCode = "422", description = "Key already used with other content",
            content = {})
    @ApiResponse(responseCode = "503", description = "The database cannot answer; retry",
            content = {})
    @PostMapping(consumes = "application/json", produces = "application/json")
    ResponseEntity<CreatedNoticeResponse> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @Parameter(description = "Unique per notice and recipient, at most 128 characters",
                    example = "welcome:3f1c2a9e-5b7d-4e21-9c4a-1d2e3f4a5b6c")
                    @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String key,
            @RequestBody CreateNoticeRequest body) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw badRequest(IDEMPOTENCY_KEY + " is required: letters, digits and :._- only, "
                    + "at most 128 characters");
        }
        CreatedNotice result = notices.create(validated(body), key);
        log.atInfo()
                .addKeyValue("event", "notice_created")
                .addKeyValue("notice_id", result.notice().id())
                .addKeyValue("type", result.notice().type())
                .addKeyValue("replayed", result.replayed())
                .addKeyValue("client", caller.getSubject())
                .log("Notice created");
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(REPLAYED, String.valueOf(result.replayed()))
                .body(CreatedNoticeResponse.from(result.notice()));
    }

    private static NewNotice validated(CreateNoticeRequest body) {
        if (body.recipientId() == null || !RECIPIENT.matcher(body.recipientId()).matches()) {
            throw badRequest("recipient_id is required");
        }
        if (body.type() == null || !TYPE.matcher(body.type()).matches()) {
            throw badRequest("type must be capital letters, digits or _, at most 32");
        }
        requireText("title", body.title(), MAX_TITLE);
        requireText("message", body.message(), MAX_MESSAGE);
        return new NewNotice(body.recipientId(), body.type(), body.title(), body.message());
    }

    private static void requireText(String name, String value, int max) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw badRequest(name + " is required, at most " + max + " characters");
        }
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
