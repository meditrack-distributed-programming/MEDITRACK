package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A directory kept in memory. The last password is remembered only to check that it was passed. */
class FakeProvisioning implements DirectoryProvisioningPort {

    final Map<String, UUID> accounts = new HashMap<>();
    final Map<String, String> passwords = new HashMap<>();
    RuntimeException failure;

    @Override
    public UUID createPatient(String username, String password) {
        if (failure != null) {
            throw failure;
        }
        if (accounts.containsKey(username)) {
            throw new UsernameTakenException();
        }
        UUID id = UUID.randomUUID();
        accounts.put(username, id);
        passwords.put(username, password);
        return id;
    }

    @Override
    public void deletePatient(String username) {
        accounts.remove(username);
        passwords.remove(username);
    }
}
