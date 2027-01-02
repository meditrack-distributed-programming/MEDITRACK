package ec.edu.uce.meditrack.audit.controller;

import ec.edu.uce.meditrack.audit.model.AuditPage;
import ec.edu.uce.meditrack.audit.service.AuditQueryService;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * REST API of the trail (openapi.yaml): read only, for the roles AUDITOR and ADMIN (SecurityConfig).
 * A search names one resource or one request; the whole trail is never returned at once.
 */
@RestController
@RequestMapping("/api/v1/audit")
class AuditController {

    private static final Logger log = LoggerFactory.getLogger(AuditController.class);
    // A referral id (uuid) or a correlation id: letters, digits and hyphens, as in the events
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final int MAX_SIZE = 100;

    private final AuditQueryService queries;

    AuditController(AuditQueryService queries) {
        this.queries = queries;
    }

    @GetMapping(produces = "application/json")
    AuditPageResponse search(
            @AuthenticationPrincipal Jwt token,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) String correlationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        if ((resourceId == null) == (correlationId == null)) {
            throw badRequest("Send either resourceId or correlationId");
        }
        if (page < 0 || page > 10_000 || size < 1 || size > MAX_SIZE) {
            throw badRequest("page must be 0 or more and size between 1 and " + MAX_SIZE);
        }
        String value = resourceId != null ? resourceId : correlationId;
        if (!ID.matcher(value).matches()) {
            throw badRequest("Use 1 to 64 letters, digits or hyphens");
        }
        AuditPage found = resourceId != null
                ? queries.trailOfResource(resourceId, page, size)
                : queries.trailOfRequest(correlationId, page, size);
        // Reading the trail is itself recorded: who looked, and for what kind of search
        log.atInfo().addKeyValue("event", "audit_trail_read")
                .addKeyValue("actor", token.getSubject())
                .addKeyValue("search", resourceId != null ? "resource" : "correlation")
                .log("The audit trail was read");
        return AuditPageResponse.from(found);
    }

    private static ResponseStatusException badRequest(String detail) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail);
    }
}
