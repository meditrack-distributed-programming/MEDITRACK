package ec.edu.uce.meditrack.tracking.adapters.web;

import ec.edu.uce.meditrack.tracking.ports.in.ListPendingReferrals;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The list of a receiving coordinator (SRS FR-028): the referrals that wait for the receipt or the
 * review of their facility, the overdue ones first. The facility comes only from the token (the
 * {@code facility_id} claim that Keycloak reads from the directory), never from a parameter, so a
 * coordinator never sees another facility. Only the receiving coordinators get here (SecurityConfig).
 */
@RestController
@RequestMapping("/api/v1/tracking")
class PendingReferralsController {

    private final ListPendingReferrals listPendingReferrals;

    PendingReferralsController(ListPendingReferrals listPendingReferrals) {
        this.listPendingReferrals = listPendingReferrals;
    }

    @GetMapping(value = "/pending", produces = "application/json")
    PendingReferralResponse.Page pending(@AuthenticationPrincipal Jwt caller) {
        String facility = caller.getClaimAsString("facility_id");
        if (facility == null || facility.isBlank()) {
            // A coordinator without a facility in the directory has no list to see
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The token has no facility");
        }
        return PendingReferralResponse.Page.from(listPendingReferrals.pendingAt(facility));
    }
}
