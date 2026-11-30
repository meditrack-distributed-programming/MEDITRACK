package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Rules of the registration, with the directory and the database in memory. */
class RegisterPatientServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");
    private static final URI VERIFY = URI.create("https://meditrack.example/api/v1/auth/verify");
    private static final PatientRegistration ANA =
            new PatientRegistration("patient.ana", "Synthetic-Pass-2026", "ana+demo@example.com");

    private final FakeProvisioning directory = new FakeProvisioning();
    private final FakeRegistrations registrations = new FakeRegistrations();
    private final RegisterPatientService service = new RegisterPatientService(
            directory, registrations, new VerificationTokens(), VERIFY, Duration.ofHours(24),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void createsTheDirectoryAccountAndAPendingAccountWithItsEvent() {
        UUID accountId = service.register(ANA);

        PendingPatient pending = registrations.byHash.values().iterator().next();
        assertThat(pending.accountId()).isEqualTo(accountId);
        assertThat(pending.directoryId()).isEqualTo(directory.accounts.get("patient.ana"));
        assertThat(pending.patientId()).matches("PAT-REG-[0-9A-F]{10}");
        assertThat(pending.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        assertThat(directory.passwords).containsEntry("patient.ana", "Synthetic-Pass-2026");

        OutboxEvent event = registrations.events.getFirst();
        assertThat(event.type()).isEqualTo(OutboxEvent.PATIENT_REGISTERED);
        assertThat(event.aggregateId()).isEqualTo(accountId);
        assertThat(event.data()).containsEntry("email", "ana+demo@example.com")
                .containsEntry("username", "patient.ana")
                .containsEntry("account_id", accountId.toString())
                .doesNotContainKey("password");
    }

    @Test
    void storesOnlyTheHashOfTheTokenOfTheLink() {
        service.register(ANA);

        String link = registrations.events.getFirst().data().get("verification_url");
        assertThat(link).startsWith(VERIFY + "?token=");
        String token = link.substring(link.indexOf("token=") + 6);
        assertThat(token).matches("[A-Za-z0-9_-]{43}");
        PendingPatient pending = registrations.byHash.values().iterator().next();
        assertThat(pending.tokenHash()).isEqualTo(VerificationTokens.hash(token)).isNotEqualTo(token);
    }

    @Test
    void refusesANameKnownToMediTrackWithoutContactingTheDirectory() {
        registrations.usernames.add("patient.ana");
        directory.failure = new IllegalStateException("must not be called");

        assertThatThrownBy(() -> service.register(ANA)).isInstanceOf(UsernameTakenException.class);
    }

    @Test
    void refusesANameThatExistsOnlyInTheDirectory() {
        directory.accounts.put("patient.ana", UUID.randomUUID());

        assertThatThrownBy(() -> service.register(ANA)).isInstanceOf(UsernameTakenException.class);
        assertThat(registrations.events).isEmpty();
    }

    @Test
    void passesOnTheRefusalOfThePasswordPolicy() {
        directory.failure = new WeakPasswordException();

        assertThatThrownBy(() -> service.register(ANA)).isInstanceOf(WeakPasswordException.class);
        assertThat(registrations.events).isEmpty();
    }

    @Test
    void passesOnAnUnavailableDirectory() {
        directory.failure = new DirectoryUnavailableException(new IllegalStateException("down"));

        assertThatThrownBy(() -> service.register(ANA))
                .isInstanceOf(DirectoryUnavailableException.class);
    }

    @Test
    void removesTheDirectoryAccountWhenTheDatabaseFails() {
        registrations.failOnSave = true;

        assertThatThrownBy(() -> service.register(ANA))
                .isInstanceOf(AccountStoreUnavailableException.class);
        assertThat(directory.accounts).doesNotContainKey("patient.ana");
    }

    @Test
    void givesEveryRegistrationItsOwnLinkAndPatient() {
        service.register(ANA);
        service.register(new PatientRegistration(
                "patient.luis", "Synthetic-Pass-2026", "luis+demo@example.com"));

        assertThat(registrations.byHash).hasSize(2);
        assertThat(registrations.byHash.values()).extracting(PendingPatient::patientId)
                .doesNotHaveDuplicates();
    }
}
