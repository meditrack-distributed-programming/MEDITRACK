package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.query.ReferralQueries;
import ec.edu.uce.meditrack.referrals.query.ReferralSearch;
import ec.edu.uce.meditrack.referrals.query.Viewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The operations that read referrals (the query side). They answer from the read model and never
 * touch the database of the commands. What each person sees is decided from their token, never from
 * a parameter.
 */
@RestController
@RequestMapping("/api/v1/referrals")
@Tag(name = "Referral queries", description = "Read referrals")
@SecurityRequirement(name = "bearerAuth")
class ReferralQueryController {

    private final ReferralQueries queries;

    ReferralQueryController(ReferralQueries queries) {
        this.queries = queries;
    }

    @Operation(summary = "List the referrals the caller may see",
            description = "Newest change first. A physician sees the referrals they sent, a "
                    + "coordinator those of their facility, a patient their own.")
    @ApiResponse(responseCode = "200", description = "One page of referrals, possibly empty")
    @ApiResponse(responseCode = "400", description = "A parameter is not valid", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "403", description = "The token has no role for referrals", content = {})
    @ApiResponse(responseCode = "503", description = "The read model does not answer", content = {})
    @GetMapping(produces = "application/json")
    ReferralPageResponse list(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestParam(required = false) ReferralStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Viewer viewer = CallerViewer.from(caller);
        return ReferralPageResponse.from(queries.list(viewer, status, page, size));
    }

    @Operation(summary = "Search referrals",
            description = "The same visibility as the list, plus plain text and filters. The text is "
                    + "never read as a query language.")
    @ApiResponse(responseCode = "200", description = "One page of referrals that match, possibly empty")
    @ApiResponse(responseCode = "400", description = "A parameter is not valid", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "403", description = "The token has no role for referrals", content = {})
    @ApiResponse(responseCode = "503", description = "The read model does not answer", content = {})
    @GetMapping(value = "/search", produces = "application/json")
    ReferralPageResponse search(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestParam(name = "q", required = false) String text,
            @RequestParam(required = false) ReferralStatus status,
            @RequestParam(required = false) String facilityId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Viewer viewer = CallerViewer.from(caller);
        FacilityId facility = facilityId == null ? null : new FacilityId(facilityId);
        return ReferralPageResponse.from(queries.search(
                viewer, new ReferralSearch(text, status, facility, from, to, page, size)));
    }

    @Operation(summary = "Read one referral with its history",
            description = "A referral outside what the caller may see answers 404, not 403. For a "
                    + "patient the summary and the reasons of the history are left out.")
    @ApiResponse(responseCode = "200", description = "The referral and its history")
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "403", description = "The token has no role for referrals", content = {})
    @ApiResponse(responseCode = "404", description = "There is no such referral for the caller", content = {})
    @ApiResponse(responseCode = "503", description = "The read model does not answer", content = {})
    @GetMapping(value = "/{id}", produces = "application/json")
    ReferralDetailResponse get(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller, @PathVariable UUID id) {
        return ReferralDetailResponse.from(queries.get(CallerViewer.from(caller), id));
    }
}
