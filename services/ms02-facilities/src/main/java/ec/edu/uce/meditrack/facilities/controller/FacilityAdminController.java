package ec.edu.uce.meditrack.facilities.controller;

import ec.edu.uce.meditrack.facilities.model.Facility;
import ec.edu.uce.meditrack.facilities.model.FacilityNotFoundException;
import ec.edu.uce.meditrack.facilities.service.FacilityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Changes to the catalog. Only the ADMIN role may call it (decided in SecurityConfig). There is no
 * delete operation: a facility is deactivated with {@code active=false}.
 */
@RestController
@RequestMapping("/api/v1/facilities")
@Tag(name = "Facilities administration", description = "Change the catalog (role ADMIN only)")
@SecurityRequirement(name = "bearerAuth")
class FacilityAdminController {

    private static final Logger log = LoggerFactory.getLogger(FacilityAdminController.class);
    private static final Pattern FACILITY_ID = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private final FacilityService facilities;

    FacilityAdminController(FacilityService facilities) {
        this.facilities = facilities;
    }

    @Operation(summary = "Add a facility to the catalog")
    @ApiResponse(responseCode = "201", description = "Facility created, active")
    @ApiResponse(responseCode = "400", description = "A field is missing or has a wrong value", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "403", description = "The caller is not ADMIN", content = {})
    @ApiResponse(responseCode = "409", description = "A facility with that id already exists", content = {})
    @ApiResponse(responseCode = "503", description = "The database does not answer", content = {})
    @PostMapping(consumes = "application/json", produces = "application/json")
    ResponseEntity<FacilityResponse> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @Valid @RequestBody CreateFacilityRequest request) {
        Facility created = facilities.create(request.toModel());
        audit("facility_created", created.id(), caller);
        return ResponseEntity.created(URI.create("/api/v1/facilities/" + created.id()))
                .body(FacilityResponse.from(created));
    }

    @Operation(summary = "Change a facility or deactivate it")
    @ApiResponse(responseCode = "200", description = "The facility after the change")
    @ApiResponse(responseCode = "400", description = "Nothing to change, or a wrong or unknown field", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "403", description = "The caller is not ADMIN", content = {})
    @ApiResponse(responseCode = "404", description = "There is no facility with that id", content = {})
    @ApiResponse(responseCode = "503", description = "The database does not answer", content = {})
    @PatchMapping(path = "/{id}", consumes = "application/json", produces = "application/json")
    FacilityResponse update(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @PathVariable String id,
            @Valid @RequestBody UpdateFacilityRequest request) {
        if (!FACILITY_ID.matcher(id).matches() || id.length() < 3 || id.length() > 40) {
            throw new FacilityNotFoundException();
        }
        if (request.toModel().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one field must be sent");
        }
        Facility changed = facilities.update(id, request.toModel());
        audit("facility_changed", changed.id(), caller);
        return FacilityResponse.from(changed);
    }

    /** Who changed the catalog, without the content of the change. */
    private static void audit(String event, String facilityId, Jwt caller) {
        log.atInfo()
                .addKeyValue("facilityId", facilityId)
                .addKeyValue("actor", caller.getSubject())
                .log(event);
    }
}
