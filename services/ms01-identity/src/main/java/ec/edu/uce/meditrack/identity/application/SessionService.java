package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.domain.RefreshToken;
import ec.edu.uce.meditrack.identity.domain.SessionTokens;
import ec.edu.uce.meditrack.identity.ports.in.SessionUseCase;
import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.RefreshTokenRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Sessions with rotating refresh tokens (NIST SP 800-63B, AAL2): a token ends after a period without
 * use, the session ends a fixed time after the sign-in, and each token can be exchanged only once.
 */
public class SessionService implements SessionUseCase {

    private final RefreshTokenRepositoryPort store;
    private final AccountRepositoryPort accounts;
    private final TokenIssuerPort tokens;
    private final VerificationTokens random;
    private final Duration idleTimeout;
    private final Duration maxLifetime;
    private final Clock clock;

    public SessionService(RefreshTokenRepositoryPort store, AccountRepositoryPort accounts,
            TokenIssuerPort tokens, VerificationTokens random, Duration idleTimeout,
            Duration maxLifetime, Clock clock) {
        this.store = store;
        this.accounts = accounts;
        this.tokens = tokens;
        this.random = random;
        this.idleTimeout = idleTimeout;
        this.maxLifetime = maxLifetime;
        this.clock = clock;
    }

    @Override
    public String start(String username) {
        Instant now = clock.instant();
        return newToken(username.toLowerCase(Locale.ROOT), UUID.randomUUID(),
                now.plus(maxLifetime), now);
    }

    @Override
    public SessionTokens refresh(String refreshToken) {
        RefreshToken current = store.findByHash(VerificationTokens.hash(refreshToken))
                .orElseThrow(InvalidCredentialsException::new);
        if (current.used() || !store.markUsed(current.hash())) {
            // A token that comes back after its exchange was copied: nobody keeps this session
            store.closeFamily(current.familyId());
            throw new InvalidCredentialsException();
        }
        Instant now = clock.instant();
        if (!now.isBefore(current.expiresAt())) {
            throw new InvalidCredentialsException();
        }
        // The account may have been disabled or lost its roles since the sign-in
        Account account = accounts.findByUsername(current.username())
                .filter(Account::maySignIn)
                .orElseThrow(InvalidCredentialsException::new);
        String next = newToken(current.username(), current.familyId(), current.sessionEndsAt(), now);
        return new SessionTokens(tokens.issue(account), next, current.username());
    }

    @Override
    public void end(String refreshToken) {
        store.findByHash(VerificationTokens.hash(refreshToken))
                .ifPresent(token -> store.closeFamily(token.familyId()));
    }

    private String newToken(String username, UUID familyId, Instant sessionEndsAt, Instant now) {
        String token = random.newToken();
        Instant idleEnd = now.plus(idleTimeout);
        Instant expiresAt = idleEnd.isBefore(sessionEndsAt) ? idleEnd : sessionEndsAt;
        store.save(new RefreshToken(VerificationTokens.hash(token), familyId, username, expiresAt,
                sessionEndsAt, false));
        return token;
    }
}
