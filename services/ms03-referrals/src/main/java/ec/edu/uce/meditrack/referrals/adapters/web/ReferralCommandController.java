package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.ports.in.SubmitReferral;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The operations that change a referral (the write side). Each one calls one use case and answers
 * with the complete new state of the referral.
 */
@RestController
@RequestMapping("/api/v1/referrals")
@Tag(name = "Referral commands", description = "Change a referral")
@SecurityRequirement(name = "bearerAuth")
class ReferralCommandController {

    private static final Logger log = LoggerFactory.getLogger(ReferralCommandController.class);
    private static final Pattern CORRELATION_ID = Pattern.compile("[A-Za-z0-9-]{1,64}");

    private final SubmitReferral submitReferral;

    ReferralCommandController(SubmitReferral submitReferral) {
        this.submitReferral = submitReferral;
    }

    @Operation(summary = "Send a referral",
            description = "Creates a referral in status SUBMITTED, version 1, for the physician of the "
                    + "origin facility in the token.")
    @ApiResponse(responseCode = "201", description = "Referral created")
    @ApiResponse(responseCode = "400", description = "A field is missing or wrong, or the destination "
            + "cannot receive the referral", content = {})
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = {})
    @ApiResponse(responseCode = "403", description = "The caller is not a physician", content = {})
    @ApiResponse(responseCode = "503", description = "The catalog of facilities or the database does "
            + "not answer; nothing was stored", content = {})
    @PostMapping(consumes = "application/json", produces = "application/json")
    ResponseEntity<ReferralResponse> submit(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationHeader,
            @Valid @RequestBody SubmitReferralRequest request) {
        Actor physician = CallerActor.from(caller);
        String correlationId = correlationId(correlationHeader);

        Referral referral = submitReferral.submit(physician, request.toCommand(), correlationId);

        log.atInfo()
                .addKeyValue("referralId", referral.id())
                .addKeyValue("actor", physician.subject())
                .addKeyValue("correlationId", correlationId)
                .log("referral_submitted");
        return ResponseEntity.created(URI.create("/api/v1/referrals/" + referral.id()))
                .header("X-Correlation-Id", correlationId)
                .body(ReferralResponse.from(referral));
    }

    /** The id the client sent, if it is well formed; a new one otherwise. */
    private static String correlationId(String header) {
        if (header != null && CORRELATION_ID.matcher(header).matches()) {
            return header;
        }
        return UUID.randomUUID().toString();
    }
}
