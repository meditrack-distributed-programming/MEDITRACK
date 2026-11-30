package ec.edu.uce.meditrack.notifications.controller;

import ec.edu.uce.meditrack.notifications.model.NoticeNotFoundException;
import ec.edu.uce.meditrack.notifications.service.NoticeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Inbox of the caller. The recipient is always the {@code sub} claim of the token, never a value
 * sent by the client.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Inbox", description = "Notices of the signed-in person")
@SecurityRequirement(name = "bearerAuth")
class NoticeController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern NOTICE_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final NoticeService notices;

    NoticeController(NoticeService notices) {
        this.notices = notices;
    }

    @Operation(summary = "List my notices, newest first")
    @ApiResponse(responseCode = "200", description = "One page of the inbox")
    @ApiResponse(responseCode = "400", description = "Wrong limit or cursor", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @GetMapping(produces = "application/json")
    NoticeListResponse list(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @Parameter(description = "Notices per page, from 1 to 100")
                    @RequestParam(defaultValue = "20") int limit,
            @Parameter(description = "Value of next_cursor of the previous page")
                    @RequestParam(required = false) String cursor) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw badRequest("limit must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (cursor != null && !NOTICE_ID.matcher(cursor).matches()) {
            throw badRequest("Invalid cursor");
        }
        return NoticeListResponse.from(notices.list(caller.getSubject(), limit, cursor));
    }

    @Operation(summary = "Mark one of my notices as read")
    @ApiResponse(responseCode = "200", description = "The notice; read_at keeps the first date")
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "404", description = "I have no such notice", content = {})
    @PatchMapping(path = "/{id}/read", produces = "application/json")
    NoticeResponse markAsRead(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @PathVariable String id) {
        if (!NOTICE_ID.matcher(id).matches()) {
            throw new NoticeNotFoundException();
        }
        return NoticeResponse.from(notices.markAsRead(caller.getSubject(), id));
    }

    private static ResponseStatusException badRequest(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
