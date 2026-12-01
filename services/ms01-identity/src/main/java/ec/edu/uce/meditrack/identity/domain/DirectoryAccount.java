package ec.edu.uce.meditrack.identity.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Account that the institutional directory has authenticated.
 *
 * @param objectGuid identifier assigned by the directory; it does not change when the account is
 *     renamed or moved
 * @param username user name as stored in the directory
 * @param name full name of the person, or {@code null} when the directory has none
 */
public record DirectoryAccount(UUID objectGuid, String username, String name) {

    public DirectoryAccount {
        Objects.requireNonNull(objectGuid, "objectGuid");
        Objects.requireNonNull(username, "username");
        name = name == null || name.isBlank() ? null : name.strip();
    }

    public DirectoryAccount(UUID objectGuid, String username) {
        this(objectGuid, username, null);
    }
}
