package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.ports.in.AcceptReferral;
import ec.edu.uce.meditrack.referrals.ports.in.CloseReferral;
import ec.edu.uce.meditrack.referrals.ports.in.ReceiveReferral;
import ec.edu.uce.meditrack.referrals.ports.in.ResubmitReferral;
import ec.edu.uce.meditrack.referrals.ports.in.ReturnReferral;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The operations that change a referral (the write side). Each one calls one use case and answers
 * with the complete new state of the referral, history included. The answer comes from what the
 * command stored, not from the read model, so a client can show it at once.
 */
@RestController
@RequestMapping("/api/v1/referrals")
@Tag(name = "Referral commands", description = "Change a referral")
@SecurityRequirement(name = "bearerAuth")
class ReferralCommandController {

    private static final Logger log = LoggerFactory.getLogger(ReferralCommandController.class);
    private static final Pattern CORRELATION_ID = Pattern.compile("[A-Za-z0-9-]{1,64}");

    private final SubmitReferral submitReferral;
    private final ReceiveReferral receiveReferral;
    private final AcceptReferral acceptReferral;
    private final ReturnReferral returnReferral;
    private final ResubmitReferral resubmitReferral;
    private final CloseReferral closeReferral;

    ReferralCommandController(
            SubmitReferral submitReferral,
            ReceiveReferral receiveReferral,
            AcceptReferral acceptReferral,
            ReturnReferral returnReferral,
            ResubmitReferral resubmitReferral,
            CloseReferral closeReferral) {
        this.submitReferral = submitReferral;
        this.receiveReferral = receiveReferral;
        this.acceptReferral = acceptReferral;
        this.returnReferral = returnReferral;
        this.resubmitReferral = resubmitReferral;
        this.closeReferral = closeReferral;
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
    ResponseEntity<ReferralDetailResponse> submit(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationHeader,
            @Valid @RequestBody SubmitReferralRequest request) {
        Actor physician = CallerActor.from(caller);
        String correlationId = correlationId(correlationHeader);

        Referral referral = submitReferral.submit(physician, request.toCommand(), correlationId);

        logChange("referral_submitted", referral, physician, correlationId);
        return ResponseEntity.created(URI.create("/api/v1/referrals/" + referral.id()))
                .header("X-Correlation-Id", correlationId)
                .body(ReferralDetailResponse.from(referral));
    }

    @Operation(summary = "Confirm that the destination received the referral",
            description = "SUBMITTED to RECEIVED. Only the receiving coordinator of the destination.")
    @ApiResponse(responseCode = "200", description = "Referral changed")
    @ApiResponse(responseCode = "403", description = "Wrong role or facility", content = {})
    @ApiResponse(responseCode = "404", description = "The referral does not exist", content = {})
    @ApiResponse(responseCode = "409", description = "The referral is not SUBMITTED, or it changed at "
            + "the same time", content = {})
    @PostMapping(value = "/{id}/receive", produces = "application/json")
    ResponseEntity<ReferralDetailResponse> receive(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationHeader,
            @PathVariable UUID id) {
        Actor coordinator = CallerActor.from(caller);
        String correlationId = correlationId(correlationHeader);

        Referral referral = receiveReferral.receive(coordinator, id, correlationId);

        return changed("referral_received", referral, coordinator, correlationId);
    }

    @Operation(summary = "Accept the referral",
            description = "RECEIVED to ACCEPTED. Only the receiving coordinator of the destination.")
    @ApiResponse(responseCode = "200", description = "Referral changed")
    @ApiResponse(responseCode = "403", description = "Wrong role or facility", content = {})
    @ApiResponse(responseCode = "404", description = "The referral does not exist", content = {})
    @ApiResponse(responseCode = "409", description = "The referral is not RECEIVED, or it changed at "
            + "the same time", content = {})
    @PostMapping(value = "/{id}/accept", produces = "application/json")
    ResponseEntity<ReferralDetailResponse> accept(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationHeader,
            @PathVariable UUID id) {
        Actor coordinator = CallerActor.from(caller);
        String correlationId = correlationId(correlationHeader);

        Referral referral = acceptReferral.accept(coordinator, id, correlationId);

        return changed("referral_accepted", referral, coordinator, correlationId);
    }

    @Operation(summary = "Return the referral for correction",
            description = "RECEIVED to RETURNED, with a reason. Only the receiving coordinator of the "
                    + "destination.")
    @ApiResponse(responseCode = "200", description = "Referral changed")
    @ApiResponse(responseCode = "400", description = "The reason is missing or too long", content = {})
    @ApiResponse(responseCode = "403", description = "Wrong role or facility", content = {})
    @ApiResponse(responseCode = "404", description = "The referral does not exist", content = {})
    @ApiResponse(responseCode = "409", description = "The referral is not RECEIVED, or it changed at "
            + "the same time", content = {})
    @PostMapping(value = "/{id}/return", consumes = "application/json", produces = "application/json")
    ResponseEntity<ReferralDetailResponse> returnForCorrection(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationHeader,
            @PathVariable UUID id,
            @Valid @RequestBody ReturnReferralRequest request) {
        Actor coordinator = CallerActor.from(caller);
        String correlationId = correlationId(correlationHeader);

        Referral referral =
                returnReferral.returnForCorrection(coordinator, id, request.reason(), correlationId);

        return changed("referral_returned", referral, coordinator, correlationId);
    }

    @Operation(summary = "Send a returned referral again",
            description = "RETURNED to SUBMITTED, version + 1. Any physician of the origin facility. "
                    + "The body is optional: a field that is absent keeps its value. The destination "
                    + "and the type are checked again and the earlier history is kept.")
    @ApiResponse(responseCode = "200", description = "Referral changed")
    @ApiResponse(responseCode = "400", description = "A value is wrong, or the destination cannot "
            + "receive the referral", content = {})
    @ApiResponse(responseCode = "403", description = "Wrong role or facility", content = {})
    @ApiResponse(responseCode = "404", description = "The referral does not exist", content = {})
    @ApiResponse(responseCode = "409", description = "The referral is not RETURNED, or it changed at "
            + "the same time", content = {})
    @ApiResponse(responseCode = "503", description = "The catalog of facilities or the database does "
            + "not answer; nothing was stored", content = {})
    @PostMapping(value = "/{id}/resubmit", produces = "application/json")
    ResponseEntity<ReferralDetailResponse> resubmit(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationHeader,
            @PathVariable UUID id,
            @RequestBody(required = false) ResubmitReferralRequest request) {
        Actor physician = CallerActor.from(caller);
        String correlationId = correlationId(correlationHeader);

        Referral referral = resubmitReferral.resubmit(
                physician, id, ResubmitReferralRequest.toCommand(request), correlationId);

        return changed("referral_resubmitted", referral, physician, correlationId);
    }

    @Operation(summary = "Close the referral",
            description = "ACCEPTED to CLOSED. Only the originating coordinator of the origin facility. "
                    + "A closed referral accepts no more changes.")
    @ApiResponse(responseCode = "200", description = "Referral changed")
    @ApiResponse(responseCode = "403", description = "Wrong role or facility", content = {})
    @ApiResponse(responseCode = "404", description = "The referral does not exist", content = {})
    @ApiResponse(responseCode = "409", description = "The referral is not ACCEPTED, or it changed at "
            + "the same time", content = {})
    @PostMapping(value = "/{id}/close", produces = "application/json")
    ResponseEntity<ReferralDetailResponse> close(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt caller,
            @RequestHeader(name = "X-Correlation-Id", required = false) String correlationHeader,
            @PathVariable UUID id) {
        Actor coordinator = CallerActor.from(caller);
        String correlationId = correlationId(correlationHeader);

        Referral referral = closeReferral.close(coordinator, id, correlationId);

        return changed("referral_closed", referral, coordinator, correlationId);
    }

    /** 200 with the new state of the referral and the correlation id. */
    private static ResponseEntity<ReferralDetailResponse> changed(
            String logEvent, Referral referral, Actor actor, String correlationId) {
        logChange(logEvent, referral, actor, correlationId);
        return ResponseEntity.ok()
                .header("X-Correlation-Id", correlationId)
                .body(ReferralDetailResponse.from(referral));
    }

    private static void logChange(String logEvent, Referral referral, Actor actor, String correlationId) {
        log.atInfo()
                .addKeyValue("referralId", referral.id())
                .addKeyValue("actor", actor.subject())
                .addKeyValue("correlationId", correlationId)
                .log(logEvent);
    }

    /** The id the client sent, if it is well formed; a new one otherwise. */
    private static String correlationId(String header) {
        if (header != null && CORRELATION_ID.matcher(header).matches()) {
            return header;
        }
        return UUID.randomUUID().toString();
    }
}
