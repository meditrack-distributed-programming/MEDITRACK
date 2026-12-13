package ec.edu.uce.meditrack.facilities.controller;

import ec.edu.uce.meditrack.facilities.model.FacilityFilter;
import ec.edu.uce.meditrack.facilities.model.FacilityNotFoundException;
import ec.edu.uce.meditrack.facilities.service.FacilityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Read side of the catalog. Who may call it is decided in SecurityConfig, as in openapi.yaml. */
@RestController
@RequestMapping("/api/v1/facilities")
@Tag(name = "Facilities", description = "Read the catalog of healthcare facilities")
@SecurityRequirement(name = "bearerAuth")
class FacilityController {

    private static final int MAX_NETWORK_ID_LENGTH = 40;
    private static final Pattern FACILITY_ID = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private final FacilityService facilities;

    FacilityController(FacilityService facilities) {
        this.facilities = facilities;
    }

    @Operation(summary = "List facilities, ordered by name")
    @ApiResponse(responseCode = "200", description = "The facilities that match, possibly none")
    @ApiResponse(responseCode = "400", description = "A filter has a wrong value", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "503", description = "The database does not answer", content = {})
    @GetMapping(produces = "application/json")
    FacilityListResponse list(
            @Parameter(description = "true (default): only active facilities; false: only inactive ones")
                    @RequestParam(defaultValue = "true") boolean active,
            @Parameter(description = "Keep only facilities that do or do not offer traumatology")
                    @RequestParam(required = false) Boolean traumatologyEnabled,
            @Parameter(description = "Keep only the facilities of that network")
                    @RequestParam(required = false) String networkId) {
        if (networkId != null && (networkId.isBlank() || networkId.length() > MAX_NETWORK_ID_LENGTH)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "networkId must have between 1 and " + MAX_NETWORK_ID_LENGTH + " characters");
        }
        return FacilityListResponse.from(
                facilities.list(new FacilityFilter(active, traumatologyEnabled, networkId)));
    }

    @Operation(summary = "Read one facility, active or not")
    @ApiResponse(responseCode = "200", description = "The facility")
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "404", description = "There is no facility with that id", content = {})
    @ApiResponse(responseCode = "503", description = "The database does not answer", content = {})
    @GetMapping(path = "/{id}", produces = "application/json")
    FacilityResponse get(@PathVariable String id) {
        // An id that cannot exist is "not found" without touching the database
        if (!FACILITY_ID.matcher(id).matches() || id.length() < 3 || id.length() > 40) {
            throw new FacilityNotFoundException();
        }
        return FacilityResponse.from(facilities.get(id));
    }
}
