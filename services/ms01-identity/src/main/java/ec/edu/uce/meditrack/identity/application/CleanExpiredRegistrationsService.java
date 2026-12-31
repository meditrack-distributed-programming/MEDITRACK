package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.ports.in.CleanExpiredRegistrationsUseCase;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.ports.out.PatientRegistryPort;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import java.time.Clock;

/**
 * The timeout compensation of the registration Saga (US-63). A person who never opens the link
 * would keep their user name and their identity card blocked forever, so once the link expires the
 * three steps are undone in reverse order: the profile in MS-11, the directory account and, last,
 * the pending registration. The pending row goes last on purpose: if a step fails, the row is still
 * there and the next round tries again; every removal can be repeated safely.
 *
 * <p>Only registrations that were never verified are touched. After the expiry the link can no
 * longer activate the account, so nothing can change while the cleanup runs. The synthetic users
 * were created by the directory script and are not in the registration store, so they are never
 * touched.
 */
public class CleanExpiredRegistrationsService implements CleanExpiredRegistrationsUseCase {

    // Enough for one round; the rest wait for the next one
    private static final int ROUND_SIZE = 50;

    private final DirectoryProvisioningPort directory;
    private final PatientRegistryPort profiles;
    private final RegistrationRepositoryPort registrations;
    private final Clock clock;

    public CleanExpiredRegistrationsService(DirectoryProvisioningPort directory,
            PatientRegistryPort profiles, RegistrationRepositoryPort registrations, Clock clock) {
        this.directory = directory;
        this.profiles = profiles;
        this.registrations = registrations;
        this.clock = clock;
    }

    @Override
    public int cleanExpired() {
        int removed = 0;
        for (PendingPatient expired : registrations.findExpiredUnverified(clock.instant(), ROUND_SIZE)) {
            String patientId = expired.patientId();
            try {
                // Registrations made before the Saga have no profile in MS-11
                if (patientId != null) {
                    profiles.removeProfile(patientId);
                    SagaLog.step("expired_profile_removed", patientId);
                }
                directory.deletePatient(expired.username(), patientId);
                SagaLog.step("expired_account_removed", patientId);
                registrations.deleteUnverified(expired.accountId());
                SagaLog.step("expired_registration_removed", patientId);
                removed++;
            } catch (RuntimeException failure) {
                // The others are still cleaned; this one is tried again in the next round
                SagaLog.failed("expired_registration_not_removed", patientId, failure);
            }
        }
        return removed;
    }
}
