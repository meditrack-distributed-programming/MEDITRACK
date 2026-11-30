package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.EmailVerification;
import ec.edu.uce.meditrack.identity.domain.InvalidVerificationException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.ports.in.VerifyEmailUseCase;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.regex.Pattern;

/** Activates the account of a verification link that is known, unused and not expired. */
public class VerifyEmailService implements VerifyEmailUseCase {

    // The form produced by VerificationTokens; anything else is refused without a query
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final RegistrationRepositoryPort registrations;
    private final Clock clock;

    public VerifyEmailService(RegistrationRepositoryPort registrations, Clock clock) {
        this.registrations = registrations;
        this.clock = clock;
    }

    @Override
    public void verify(String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw new InvalidVerificationException();
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        EmailVerification verification = registrations
                .findVerification(VerificationTokens.hash(token))
                .filter(found -> found.usableAt(now))
                .orElseThrow(InvalidVerificationException::new);
        OutboxEvent activated = OutboxEvent.create(OutboxEvent.PATIENT_ACTIVATED,
                verification.accountId(),
                Map.of("account_id", verification.accountId().toString(),
                        "username", verification.username(),
                        "email", verification.email()),
                now);
        // Two clicks at the same moment: only one activates, the other sees a used link
        if (!registrations.activate(verification.accountId(), now, activated)) {
            throw new InvalidVerificationException();
        }
    }
}
