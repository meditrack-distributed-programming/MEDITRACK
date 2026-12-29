package ec.edu.uce.meditrack.referrals.adapters.web;

import ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException;
import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Turns the token of Keycloak into the person the domain talks about: the subject, the role and
 * the facility they work in. A token without a role that takes part in referrals, or without a
 * valid facility, is a person who may not act on them: 403.
 */
final class CallerActor {

    private CallerActor() {}

    static Actor from(Jwt token) {
        List<String> roles = token.getClaimAsStringList("roles");
        ActorRole role = null;
        if (roles != null) {
            for (ActorRole candidate : ActorRole.values()) {
                if (roles.contains(candidate.name())) {
                    role = candidate;
                    break;
                }
            }
        }
        String facility = token.getClaimAsString("facility_id");
        if (role == null || facility == null) {
            throw new ActionNotAllowedException("The token has no role or facility for referrals");
        }
        try {
            return new Actor(token.getSubject(), role, new FacilityId(facility));
        } catch (InvalidReferralException e) {
            throw new ActionNotAllowedException("The token has no valid facility for referrals");
        }
    }
}
