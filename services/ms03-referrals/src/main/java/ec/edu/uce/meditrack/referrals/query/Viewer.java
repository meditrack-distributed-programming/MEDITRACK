package ec.edu.uce.meditrack.referrals.query;

import ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException;
import java.util.Objects;

/**
 * The person who reads referrals. What they may see depends on the role and on one value of the
 * token: the subject of a physician, the facility of a coordinator, the patient id of a patient.
 *
 * @param role the role that decides the scope
 * @param scopeValue the value the scope is compared with; never blank
 */
public record Viewer(Role role, String scopeValue) {

    /** The roles that may read referrals. Admins and supervisors are not among them. */
    public enum Role {
        ORIGINATING_PHYSICIAN,
        ORIGINATING_COORDINATOR,
        RECEIVING_COORDINATOR,
        PATIENT
    }

    public Viewer {
        Objects.requireNonNull(role, "role");
        if (scopeValue == null || scopeValue.isBlank()) {
            throw new ActionNotAllowedException("The token has no value to scope the referrals");
        }
    }

    /** A patient never sees what the staff wrote about them: the summary and the reasons. */
    public boolean seesClinicalText() {
        return role != Role.PATIENT;
    }
}
