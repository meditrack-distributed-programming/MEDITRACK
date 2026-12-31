package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A directory kept in memory. The last password is remembered only to check that it was passed; the
 * patient id and the enabled accounts show what the directory would hold.
 */
class FakeProvisioning implements DirectoryProvisioningPort {

    final Map<String, UUID> accounts = new HashMap<>();
    final Map<String, String> passwords = new HashMap<>();
    final Map<String, String> patientIds = new HashMap<>();
    final Set<String> enabled = new HashSet<>();
    RuntimeException failure;
    /** The directory creates the account, but its answer does not arrive in time (a timeout). */
    boolean createsBeforeFailing;

    @Override
    public UUID createPatient(PatientRegistration registration, String patientId) {
        if (failure != null && !createsBeforeFailing) {
            throw failure;
        }
        String username = registration.username();
        if (accounts.containsKey(username)) {
            throw new UsernameTakenException();
        }
        UUID id = UUID.randomUUID();
        accounts.put(username, id);
        passwords.put(username, registration.password());
        patientIds.put(username, patientId);
        if (failure != null) {
            throw failure;
        }
        return id;
    }

    @Override
    public void enablePatient(String username) {
        if (failure != null) {
            throw failure;
        }
        enabled.add(username);
    }

    @Override
    public void deletePatient(String username, String patientId) {
        if (patientId != null && !patientId.equals(patientIds.get(username))) {
            return;
        }
        accounts.remove(username);
        passwords.remove(username);
        patientIds.remove(username);
        enabled.remove(username);
    }
}
