package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.PatientRegistryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.domain.TestRegistrations;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The registration Saga (US-63), with the directory, the patient registry (MS-11) and the database
 * in memory: the three steps when everything works, and the compensations when a step fails.
 */
class RegisterPatientServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");
    private static final URI VERIFY = URI.create("https://meditrack.example/api/v1/auth/verify");
    private static final PatientRegistration ANA =
            TestRegistrations.of("patient.ana", "Synthetic-Pass-2026", "ana+demo@example.com");

    private final FakeProvisioning directory = new FakeProvisioning();
    private final FakePatientRegistry profiles = new FakePatientRegistry();
    private final FakeRegistrations registrations = new FakeRegistrations();
    private final RegisterPatientService service = new RegisterPatientService(
            directory, profiles, registrations, new VerificationTokens(), VERIFY,
            Duration.ofHours(24), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void createsTheAccountTheProfileAndThePendingRegistrationWithTheSamePatientId() {
        UUID accountId = service.register(ANA);

        // Step 1: the directory account waits for the email and holds the patient id
        String patientId = directory.patientIds.get("patient.ana");
        assertThat(patientId).matches("PAT-REG-[0-9A-F]{10}");
        assertThat(directory.accounts.get("patient.ana")).isEqualTo(accountId);
        assertThat(directory.enabled).isEmpty();
        // Step 2: the profile in MS-11 has the same id and the data of the form
        assertThat(profiles.profiles).containsOnlyKeys(patientId);
        assertThat(profiles.profiles.get(patientId).nationalId())
                .isEqualTo(TestRegistrations.NATIONAL_ID);
        // Step 3: the pending registration keeps the patient id, for the cleanup, and the event
        PendingPatient pending = registrations.byHash.values().iterator().next();
        assertThat(pending.accountId()).isEqualTo(accountId);
        assertThat(pending.patientId()).isEqualTo(patientId);
        assertThat(pending.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        OutboxEvent event = registrations.events.getFirst();
        assertThat(event.type()).isEqualTo(OutboxEvent.PATIENT_REGISTERED);
        assertThat(event.data()).containsEntry("account_id", accountId.toString())
                .doesNotContainKey("password");
    }

    @Test
    void leavesToTheCleanupAProfileThatMs11CreatedAfterATimeout() {
        // MS-11 creates the profile, but MS-01 stops waiting first: the outcome is unknown
        profiles.createsBeforeFailing = true;
        profiles.failure = new PatientRegistryUnavailableException("SocketTimeoutException", null);

        assertThatThrownBy(() -> service.register(ANA))
                .isInstanceOf(PatientRegistryUnavailableException.class);
        // The account is removed at once; the registration is kept already expired, without email
        assertThat(directory.accounts).isEmpty();
        assertThat(registrations.events).isEmpty();
        String patientId = profiles.profiles.keySet().iterator().next();
        PendingPatient left = registrations.byHash.values().iterator().next();
        assertThat(left.patientId()).isEqualTo(patientId);
        assertThat(left.expiresAt()).isEqualTo(NOW);

        // The next round of the cleanup removes the late profile and frees the name and the card
        profiles.failure = null;
        new CleanExpiredRegistrationsService(directory, profiles, registrations,
                Clock.fixed(NOW.plusSeconds(1), ZoneOffset.UTC)).cleanExpired();
        assertThat(profiles.profiles).isEmpty();
        assertThat(registrations.byHash).isEmpty();
        assertThat(registrations.usernames).isEmpty();
    }

    @Test
    void leavesToTheCleanupAnAccountThatTheDirectoryCreatedAfterATimeout() {
        // A synthetic patient, created by the directory script and unknown to MS-01
        directory.accounts.put("patient01", UUID.randomUUID());
        directory.patientIds.put("patient01", "PAT-SYN-0001");
        directory.failure = new DirectoryUnavailableException(new IllegalStateException("timeout"));
        // Someone tries the name of the synthetic patient: the directory does not answer in time
        assertThatThrownBy(() -> service.register(
                TestRegistrations.of("patient01", "Synthetic-Pass-2026", "x@example.com")))
                .isInstanceOf(DirectoryUnavailableException.class);
        // Ana: the directory creates her account, but its answer does not arrive in time
        directory.createsBeforeFailing = true;
        assertThatThrownBy(() -> service.register(ANA))
                .isInstanceOf(DirectoryUnavailableException.class);
        assertThat(directory.accounts).containsKeys("patient01", "patient.ana");
        assertThat(registrations.byHash).hasSize(2);
        assertThat(registrations.events).isEmpty();

        directory.failure = null;
        new CleanExpiredRegistrationsService(directory, profiles, registrations,
                Clock.fixed(NOW.plusSeconds(1), ZoneOffset.UTC)).cleanExpired();
        // The late account is removed; the synthetic patient keeps its account, which holds
        // another patient id
        assertThat(directory.accounts).containsOnlyKeys("patient01");
        assertThat(registrations.byHash).isEmpty();
    }

    @Test
    void removesTheProfileAndTheAccountWhenTheDatabaseFails() {
        registrations.failOnSave = true;

        assertThatThrownBy(() -> service.register(ANA))
                .isInstanceOf(AccountStoreUnavailableException.class);
        assertThat(profiles.profiles).isEmpty();
        assertThat(directory.accounts).isEmpty();
    }

    @Test
    void refusesANameKnownToMediTrackWithoutContactingTheDirectory() {
        registrations.usernames.add("patient.ana");
        directory.failure = new IllegalStateException("must not be called");

        assertThatThrownBy(() -> service.register(ANA)).isInstanceOf(UsernameTakenException.class);
        assertThat(profiles.profiles).isEmpty();
    }
}
