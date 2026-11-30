package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.InvalidVerificationException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The verification link: once, before it expires, and only with the exact token. */
class VerifyEmailServiceTest {

    private static final Instant REGISTERED = Instant.parse("2026-11-30T03:00:00Z");

    private final FakeRegistrations registrations = new FakeRegistrations();
    private String token;
    private UUID accountId;

    @BeforeEach
    void registerAPatient() {
        accountId = new RegisterPatientService(new FakeProvisioning(), registrations,
                new VerificationTokens(), URI.create("http://localhost/verify"),
                Duration.ofHours(24), Clock.fixed(REGISTERED, ZoneOffset.UTC))
                .register(new PatientRegistration(
                        "patient.ana", "Synthetic-Pass-2026", "ana+demo@example.com"));
        String link = registrations.events.getFirst().data().get("verification_url");
        token = link.substring(link.indexOf("token=") + 6);
    }

    @Test
    void activatesTheAccountAndRecordsTheEvent() {
        at(REGISTERED.plus(Duration.ofHours(1))).verify(token);

        assertThat(registrations.active).containsExactly(accountId);
        OutboxEvent activated = registrations.events.getLast();
        assertThat(activated.type()).isEqualTo(OutboxEvent.PATIENT_ACTIVATED);
        assertThat(activated.data()).containsEntry("account_id", accountId.toString())
                .containsEntry("email", "ana+demo@example.com")
                .doesNotContainKey("verification_url");
    }

    @Test
    void refusesALinkUsedBefore() {
        VerifyEmailService service = at(REGISTERED.plus(Duration.ofHours(1)));
        service.verify(token);

        assertThatThrownBy(() -> service.verify(token))
                .isInstanceOf(InvalidVerificationException.class);
        assertThat(registrations.events).hasSize(2);
    }

    @Test
    void refusesAnExpiredLink() {
        assertThatThrownBy(() -> at(REGISTERED.plus(Duration.ofHours(24))).verify(token))
                .isInstanceOf(InvalidVerificationException.class);
        assertThat(registrations.active).isEmpty();
    }

    @Test
    void refusesAnUnknownOrMalformedToken() {
        VerifyEmailService service = at(REGISTERED);
        String other = new VerificationTokens().newToken();

        for (String wrong : new String[] {other, "short", null, token + "x", ""}) {
            assertThatThrownBy(() -> service.verify(wrong))
                    .isInstanceOf(InvalidVerificationException.class);
        }
        assertThat(registrations.active).isEmpty();
    }

    private VerifyEmailService at(Instant now) {
        return new VerifyEmailService(registrations, Clock.fixed(now, ZoneOffset.UTC));
    }
}
