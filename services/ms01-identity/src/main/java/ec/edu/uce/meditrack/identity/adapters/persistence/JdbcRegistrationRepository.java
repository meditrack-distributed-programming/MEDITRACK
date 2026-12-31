package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.EmailVerification;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stores the registered patients in one table, {@code email_verifications}. Each method that changes
 * data runs in one transaction together with the outbox event it produces, so the event exists if
 * and only if the change exists. The role and the patient id live in the directory.
 */
class JdbcRegistrationRepository implements RegistrationRepositoryPort {

    private final JdbcClient database;
    private final TransactionTemplate transaction;
    private final JdbcOutboxRepository outbox;

    JdbcRegistrationRepository(
            JdbcClient database, TransactionTemplate transaction, JdbcOutboxRepository outbox) {
        this.database = database;
        this.transaction = transaction;
        this.outbox = outbox;
    }

    @Override
    public boolean usernameExists(String username) {
        return run(() -> database.sql("SELECT count(*) FROM email_verifications WHERE username = ?")
                .param(username)
                .query(Long.class)
                .single() > 0);
    }

    @Override
    public void savePending(PendingPatient patient, OutboxEvent registered) {
        try {
            run(() -> transaction.execute(status -> {
                insert(patient);
                outbox.insert(registered);
                return null;
            }));
        } catch (AccountStoreUnavailableException e) {
            if (e.getCause() instanceof DuplicateKeyException) {
                // Two registrations of the same name at the same moment: the second one loses
                throw new UsernameTakenException();
            }
            throw e;
        }
    }

    @Override
    public void saveForCleanup(PendingPatient patient) {
        run(() -> insert(patient));
    }

    private int insert(PendingPatient patient) {
        return database.sql("""
                        INSERT INTO email_verifications
                            (account_id, username, email, token_hash, expires_at, patient_id)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)
                .params(patient.accountId(), patient.username(), patient.email(),
                        patient.tokenHash(), Timestamp.from(patient.expiresAt()),
                        patient.patientId())
                .update();
    }

    @Override
    public Optional<EmailVerification> findVerification(String tokenHash) {
        return run(() -> database.sql("""
                        SELECT account_id, username, email, expires_at, verified_at
                        FROM email_verifications
                        WHERE token_hash = ?
                        """)
                .param(tokenHash)
                .query((row, number) -> new EmailVerification(
                        row.getObject("account_id", UUID.class),
                        row.getString("username"),
                        row.getString("email"),
                        row.getTimestamp("expires_at").toInstant(),
                        row.getTimestamp("verified_at") == null
                                ? null
                                : row.getTimestamp("verified_at").toInstant()))
                .optional());
    }

    @Override
    public boolean activate(UUID accountId, Instant verifiedAt, OutboxEvent activated) {
        return run(() -> Boolean.TRUE.equals(transaction.execute(status -> {
            // The condition makes two simultaneous clicks safe: only one of them updates the row
            int used = database.sql("""
                            UPDATE email_verifications SET verified_at = ?
                            WHERE account_id = ? AND verified_at IS NULL
                            """)
                    .params(Timestamp.from(verifiedAt), accountId)
                    .update();
            if (used == 0) {
                return false;
            }
            outbox.insert(activated);
            return true;
        })));
    }

    @Override
    public List<PendingPatient> findExpiredUnverified(Instant now, int limit) {
        return run(() -> database.sql("""
                        SELECT account_id, username, email, token_hash, expires_at, patient_id
                        FROM email_verifications
                        WHERE verified_at IS NULL AND expires_at < ?
                        ORDER BY expires_at
                        LIMIT ?
                        """)
                .params(Timestamp.from(now), limit)
                .query((row, number) -> new PendingPatient(
                        row.getObject("account_id", UUID.class),
                        row.getString("username"),
                        row.getString("email"),
                        row.getString("token_hash"),
                        row.getTimestamp("expires_at").toInstant(),
                        row.getString("patient_id")))
                .list());
    }

    @Override
    public void deleteUnverified(UUID accountId) {
        // The condition protects an account that was verified in the meantime
        run(() -> database.sql(
                        "DELETE FROM email_verifications WHERE account_id = ? AND verified_at IS NULL")
                .param(accountId)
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
