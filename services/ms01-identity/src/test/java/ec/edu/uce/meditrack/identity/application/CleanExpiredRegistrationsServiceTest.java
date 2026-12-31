package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.identity.domain.TestRegistrations;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The timeout compensation of the registration Saga, with everything in memory. */
class CleanExpiredRegistrationsServiceTest {

    private static final Instant REGISTERED = Instant.parse("2026-12-30T10:00:00Z");
    private static final Duration LINK_LIFETIME = Duration.ofHours(24);

    private final FakeProvisioning directory = new FakeProvisioning();
    private final FakePatientRegistry profiles = new FakePatientRegistry();
    private final FakeRegistrations registrations = new FakeRegistrations();

    @Test
    void undoesAnExpiredUnverifiedRegistrationAndNothingElse() {
        UUID expired = register("patient.late");
        UUID verified = register("patient.ok");
        registrations.activate(verified, REGISTERED.plus(Duration.ofHours(1)), null);
        String verifiedProfile = directory.patientIds.get("patient.ok");
        // A synthetic patient: created by the directory script, never registered through MS-01
        directory.accounts.put("patient01", UUID.randomUUID());
        profiles.profiles.put("PAT-SYN-0001", null);

        int removed = cleanAt(REGISTERED.plus(LINK_LIFETIME).plusSeconds(1)).cleanExpired();

        assertThat(removed).isOne();
        // The expired one is gone everywhere, so its user name and identity card are free again
        assertThat(directory.accounts).doesNotContainKey("patient.late");
        assertThat(registrations.usernames).doesNotContain("patient.late");
        assertThat(registrations.byHash.values())
                .noneMatch(patient -> patient.accountId().equals(expired));
        // The verified patient and the synthetic patient keep their account and their profile
        assertThat(directory.accounts).containsKeys("patient.ok", "patient01");
        assertThat(profiles.profiles).containsOnlyKeys(verifiedProfile, "PAT-SYN-0001");
    }

    private UUID register(String username) {
        return new RegisterPatientService(directory, profiles, registrations,
                new VerificationTokens(), URI.create("http://localhost/verify"), LINK_LIFETIME,
                Clock.fixed(REGISTERED, ZoneOffset.UTC))
                .register(TestRegistrations.of(username, "Synthetic-Pass-2026",
                        username + "@example.com"));
    }

    private CleanExpiredRegistrationsService cleanAt(Instant now) {
        return new CleanExpiredRegistrationsService(directory, profiles, registrations,
                Clock.fixed(now, ZoneOffset.UTC));
    }
}
