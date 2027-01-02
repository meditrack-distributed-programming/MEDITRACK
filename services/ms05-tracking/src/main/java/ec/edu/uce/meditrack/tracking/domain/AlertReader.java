package ec.edu.uce.meditrack.tracking.domain;

import java.util.Set;

/**
 * A person who asks to read the live alerts, as their token describes them. Only a receiving
 * coordinator reads alerts, the person who confirms the receipt at the destination, and only the
 * alerts of their own facility.
 *
 * @param roles the roles of the person
 * @param facilityId the facility where they work, or null
 */
public record AlertReader(Set<String> roles, String facilityId) {

    static final String RECEIVING_COORDINATOR = "RECEIVING_COORDINATOR";

    public AlertReader {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    /** Whether this person may read the alerts of the channel. */
    public boolean mayRead(AlertChannel channel) {
        return roles.contains(RECEIVING_COORDINATOR) && channel.facilityId().equals(facilityId);
    }
}
