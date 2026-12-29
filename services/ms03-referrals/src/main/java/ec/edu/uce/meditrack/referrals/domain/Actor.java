package ec.edu.uce.meditrack.referrals.domain;

import java.util.Objects;

/**
 * The person who does something to a referral, as the token of Keycloak says: who they are, their
 * role and the facility they work in.
 *
 * @param subject the {@code sub} claim of the token
 */
public record Actor(String subject, ActorRole role, FacilityId facilityId) {

    public Actor {
        if (subject == null || subject.isBlank()) {
            throw new InvalidReferralException("The actor needs a subject");
        }
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(facilityId, "facilityId");
    }
}
