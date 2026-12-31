package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.NationalIdTakenException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.ports.in.RegisterPatientUseCase;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.ports.out.PatientRegistryPort;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Registers a patient as a Saga that MS-01 orchestrates (US-63). Each step lives in a different
 * system, so there is no shared transaction; when a step fails, the steps already done are undone
 * in reverse order (the compensations), and a failed registration leaves nothing behind.
 *
 * <ol>
 *   <li>The directory account, first because only the directory can check the password.
 *   <li>The profile in the patient registry (MS-11). If it fails, the directory account is removed.
 *   <li>The pending registration and its event, in one transaction of MS-01. If it fails, the
 *       profile and the directory account are removed.
 * </ol>
 *
 * <p>A call that gets no answer in time does not say whether it was done: a slow directory may
 * create or remove the account, and MS-11 may create the profile, after MS-01 stopped waiting. When MS-01 cannot be sure that nothing is left, it stores the registration
 * already expired and without email, and the cleanup of expired registrations repeats the
 * compensations in its next round. Every compensation can be repeated safely.
 */
public class RegisterPatientService implements RegisterPatientUseCase {

    private final DirectoryProvisioningPort directory;
    private final PatientRegistryPort profiles;
    private final RegistrationRepositoryPort registrations;
    private final VerificationTokens tokens;
    private final URI verificationUrl;
    private final Duration linkLifetime;
    private final Clock clock;

    public RegisterPatientService(DirectoryProvisioningPort directory, PatientRegistryPort profiles,
            RegistrationRepositoryPort registrations, VerificationTokens tokens,
            URI verificationUrl, Duration linkLifetime, Clock clock) {
        this.directory = directory;
        this.profiles = profiles;
        this.registrations = registrations;
        this.tokens = tokens;
        this.verificationUrl = verificationUrl;
        this.linkLifetime = linkLifetime;
        this.clock = clock;
    }

    @Override
    public UUID register(PatientRegistration registration) {
        // Earlier registrations are known here without asking the directory; the names of the
        // staff are refused by the directory itself
        if (registrations.usernameExists(registration.username())) {
            throw new UsernameTakenException();
        }
        String username = registration.username();
        // The patient id is written in the directory, which is the source the tokens are built from,
        // and it is also the id of the profile in the patient registry
        String patientId = newPatientId();

        // Step 1: the objectGUID of the directory account is also the sub of the tokens of Keycloak
        UUID accountId;
        try {
            accountId = directory.createPatient(registration, patientId);
        } catch (DirectoryUnavailableException failure) {
            // The directory may still create the account after MS-01 stopped waiting. Its objectGUID
            // is unknown, so a random id names the registration left to the cleanup
            SagaLog.failed("account_not_created", patientId, failure);
            leaveForCleanup(registration, UUID.randomUUID(), patientId, failure);
            throw failure;
        }
        SagaLog.step("account_created", patientId);

        // Step 2
        try {
            profiles.createProfile(patientId, registration);
            SagaLog.step("profile_created", patientId);
        } catch (RuntimeException failure) {
            SagaLog.failed("profile_not_created", patientId, failure);
            boolean accountRemoved = removeAccount(username, patientId, failure);
            // Only a refused identity card says for sure that MS-11 created nothing
            boolean noProfile = failure instanceof NationalIdTakenException;
            if (!accountRemoved || !noProfile) {
                leaveForCleanup(registration, accountId, patientId, failure);
            }
            throw failure;
        }

        // Step 3: the token travels only in the event; the store keeps its hash
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        String token = tokens.newToken();
        PendingPatient patient = new PendingPatient(accountId, username, registration.email(),
                VerificationTokens.hash(token), now.plus(linkLifetime), patientId);
        try {
            registrations.savePending(patient, registeredEvent(patient, token, now));
            SagaLog.step("registration_saved", patientId);
        } catch (RuntimeException failure) {
            SagaLog.failed("registration_not_saved", patientId, failure);
            removeProfile(patientId, failure);
            removeAccount(username, patientId, failure);
            throw failure;
        }
        return accountId;
    }

    private OutboxEvent registeredEvent(PendingPatient patient, String token, Instant now) {
        return OutboxEvent.create(OutboxEvent.PATIENT_REGISTERED,
                patient.accountId(),
                Map.of("account_id", patient.accountId().toString(),
                        "username", patient.username(),
                        "email", patient.email(),
                        "verification_url", verificationUrl + "?token=" + token,
                        "expires_at", patient.expiresAt().toString()),
                now);
    }

    /** Compensation of step 2. A failure is kept with the original one and does not hide it. */
    private void removeProfile(String patientId, RuntimeException failure) {
        try {
            profiles.removeProfile(patientId);
            SagaLog.step("profile_removed", patientId);
        } catch (RuntimeException alsoFailed) {
            // The cleanup of expired registrations cannot find it (step 3 failed), so it is logged
            SagaLog.failed("profile_not_removed", patientId, alsoFailed);
            failure.addSuppressed(alsoFailed);
        }
    }

    /**
     * Compensation of step 1. The account stays disabled for MediTrack if this fails too.
     *
     * @return {@code false} if the directory did not confirm the removal
     */
    private boolean removeAccount(String username, String patientId, RuntimeException failure) {
        try {
            directory.deletePatient(username, patientId);
            SagaLog.step("account_removed", patientId);
            return true;
        } catch (RuntimeException alsoFailed) {
            SagaLog.failed("account_not_removed", patientId, alsoFailed);
            failure.addSuppressed(alsoFailed);
            return false;
        }
    }

    /**
     * Leaves the undoing to the cleanup of expired registrations: the registration is stored already
     * expired, without event (no email) and with a link token that is never sent. It also keeps the
     * user name taken, so nobody else gets it before the cleanup deletes that account name.
     */
    private void leaveForCleanup(PatientRegistration registration, UUID accountId, String patientId,
            RuntimeException failure) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        PendingPatient expired = new PendingPatient(accountId, registration.username(),
                registration.email(), VerificationTokens.hash(tokens.newToken()), now, patientId);
        try {
            registrations.saveForCleanup(expired);
            SagaLog.step("left_for_cleanup", patientId);
        } catch (RuntimeException alsoFailed) {
            SagaLog.failed("not_left_for_cleanup", patientId, alsoFailed);
            failure.addSuppressed(alsoFailed);
        }
    }

    /** Id of a self-registered patient, the same in the directory and in the patient registry. */
    private String newPatientId() {
        return "PAT-REG-" + HexFormat.of().formatHex(tokens.randomBytes(5)).toUpperCase(Locale.ROOT);
    }
}
