package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.RefreshToken;
import ec.edu.uce.meditrack.identity.ports.out.RefreshTokenRepositoryPort;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Stores the refresh tokens in PostgreSQL by their hash. Values are always sent as parameters. */
class JdbcRefreshTokenRepository implements RefreshTokenRepositoryPort {

    private final JdbcClient database;

    JdbcRefreshTokenRepository(JdbcClient database) {
        this.database = database;
    }

    @Override
    public void save(RefreshToken token) {
        run(() -> database.sql("""
                        INSERT INTO refresh_tokens
                            (token_hash, family_id, username, expires_at, session_ends_at)
                        VALUES (?, ?, ?, ?, ?)
                        """)
                .params(token.hash(), token.familyId(), token.username(),
                        Timestamp.from(token.expiresAt()), Timestamp.from(token.sessionEndsAt()))
                .update());
    }

    @Override
    public Optional<RefreshToken> findByHash(String hash) {
        return run(() -> database.sql("""
                        SELECT token_hash, family_id, username, expires_at, session_ends_at, used
                        FROM refresh_tokens WHERE token_hash = ?
                        """)
                .param(hash)
                .query((row, number) -> new RefreshToken(
                        row.getString("token_hash"),
                        row.getObject("family_id", UUID.class),
                        row.getString("username"),
                        row.getTimestamp("expires_at").toInstant(),
                        row.getTimestamp("session_ends_at").toInstant(),
                        row.getBoolean("used")))
                .optional());
    }

    @Override
    public boolean markUsed(String hash) {
        return run(() -> database.sql(
                        "UPDATE refresh_tokens SET used = true WHERE token_hash = ? AND NOT used")
                .param(hash)
                .update()) == 1;
    }

    @Override
    public void closeFamily(UUID familyId) {
        run(() -> database.sql("UPDATE refresh_tokens SET used = true WHERE family_id = ?")
                .param(familyId)
                .update());
    }

    private static <T> T run(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException e) {
            throw new AccountStoreUnavailableException(e);
        }
    }
}
