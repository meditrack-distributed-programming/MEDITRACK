package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.ports.in.RegisterPatientUseCase;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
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
 * Registers a patient: the directory account first, because only the directory can check the
 * password, then the pending MediTrack account and its event in one transaction. If that transaction
 * fails, the directory account is removed again, so a failed registration leaves nothing behind.
 */
public class RegisterPatientService implements RegisterPatientUseCase {

    private final DirectoryProvisioningPort directory;
    private final RegistrationRepositoryPort registrations;
    private final VerificationTokens tokens;
    private final URI verificationUrl;
    private final Duration linkLifetime;
    private final Clock clock;

    public RegisterPatientService(DirectoryProvisioningPort directory,
            RegistrationRepositoryPort registrations, VerificationTokens tokens,
            URI verificationUrl, Duration linkLifetime, Clock clock) {
        this.directory = directory;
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
        // The patient id is written in the directory, which is the source the tokens are built from
        String patientId = newPatientId();
        // The objectGUID of the directory account is also the sub of the tokens of Keycloak
        UUID accountId = directory.createPatient(registration, patientId);

        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        String token = tokens.newToken();
        Instant expiresAt = now.plus(linkLifetime);
        PendingPatient patient = new PendingPatient(accountId, registration.username(),
                registration.email(), VerificationTokens.hash(token), expiresAt);
        OutboxEvent registered = OutboxEvent.create(OutboxEvent.PATIENT_REGISTERED,
                patient.accountId(),
                Map.of("account_id", patient.accountId().toString(),
                        "username", patient.username(),
                        "email", patient.email(),
                        "verification_url", verificationUrl + "?token=" + token,
                        "expires_at", expiresAt.toString()),
                now);
        try {
            registrations.savePending(patient, registered);
        } catch (RuntimeException failure) {
            undo(registration.username(), failure);
            throw failure;
        }
        return patient.accountId();
    }

    private void undo(String username, RuntimeException failure) {
        try {
            directory.deletePatient(username);
        } catch (RuntimeException alsoFailed) {
            // Kept with the original failure; the account stays disabled for MediTrack anyway
            failure.addSuppressed(alsoFailed);
        }
    }

    /** Local identifier of the patient until the patient registry (MS-11) exists. */
    private String newPatientId() {
        return "PAT-REG-" + HexFormat.of().formatHex(tokens.randomBytes(5)).toUpperCase(Locale.ROOT);
    }
}
