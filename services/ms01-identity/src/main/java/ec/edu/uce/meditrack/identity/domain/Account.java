package ec.edu.uce.meditrack.identity.domain;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * MediTrack account with its assignments.
 *
 * @param id identifier of the account in MediTrack
 * @param username user name, in lowercase
 * @param directoryId identifier of the directory account, or {@code null} before the first sign-in
 * @param active whether the account is enabled in MediTrack
 * @param roles application roles
 * @param facilityId facility of the account, or {@code null} when it has none
 * @param patientId patient linked to the account, or {@code null} when it has none
 */
public record Account(
        UUID id,
        String username,
        UUID directoryId,
        boolean active,
        Set<Role> roles,
        String facilityId,
        String patientId) {

    public Account {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(username, "username");
        roles = Set.copyOf(roles);
    }

    /** An account needs to be enabled and to have at least one role to receive a token. */
    public boolean maySignIn() {
        return active && !roles.isEmpty();
    }

    /** The linked patient, which only counts for an account with the patient role. */
    public Optional<String> linkedPatient() {
        return roles.contains(Role.PATIENT) ? Optional.ofNullable(patientId) : Optional.empty();
    }
}
