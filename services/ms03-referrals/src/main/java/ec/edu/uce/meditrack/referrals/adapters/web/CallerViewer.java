package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException;
import ec.edu.uce.meditrack.referrals.query.Viewer;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Turns the token of Keycloak into the person who reads referrals and the one value that limits
 * what they see: the subject of a physician, the facility of a coordinator, the {@code patient_id}
 * of a patient. A token without a role that may read referrals, or without that value, answers 403.
 */
final class CallerViewer {

    private CallerViewer() {}

    static Viewer from(Jwt token) {
        List<String> roles = token.getClaimAsStringList("roles");
        if (roles == null) {
            throw new ActionNotAllowedException("The token has no role for referrals");
        }
        for (Viewer.Role role : Viewer.Role.values()) {
            if (roles.contains(role.name())) {
                return new Viewer(role, scopeOf(role, token));
            }
        }
        throw new ActionNotAllowedException("The token has no role for referrals");
    }

    private static String scopeOf(Viewer.Role role, Jwt token) {
        return switch (role) {
            case ORIGINATING_PHYSICIAN -> token.getSubject();
            case ORIGINATING_COORDINATOR, RECEIVING_COORDINATOR -> token.getClaimAsString("facility_id");
            case PATIENT -> token.getClaimAsString("patient_id");
        };
    }
}
