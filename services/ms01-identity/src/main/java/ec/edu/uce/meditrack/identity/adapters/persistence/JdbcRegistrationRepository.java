package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.EmailVerification;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stores pending patients. Each method that changes data runs in one transaction together with the
 * outbox event it produces, so the event exists if and only if the change exists.
 */
class JdbcRegistrationRepository implements RegistrationRepositoryPort {

    // Recorded as the author of the assignments of a self-registered account
    private static final String SELF_REGISTRATION = "self-registration";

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
        return run(() -> database.sql("SELECT count(*) FROM app_accounts WHERE username = ?")
                .param(username)
                .query(Long.class)
                .single() > 0);
    }

    @Override
    public void savePending(PendingPatient patient, OutboxEvent registered) {
        try {
            run(() -> transaction.execute(status -> {
                database.sql("""
                                INSERT INTO app_accounts (id, ad_object_guid, username, status)
                                VALUES (?, ?, ?, 'PENDING')
                                """)
                        .params(patient.accountId(), patient.directoryId(), patient.username())
                        .update();
                database.sql("""
                                INSERT INTO role_assignments (account_id, role, changed_by)
                                VALUES (?, 'PATIENT', ?)
                                """)
                        .params(patient.accountId(), SELF_REGISTRATION)
                        .update();
                database.sql("""
                                INSERT INTO patient_links (account_id, patient_id, changed_by)
                                VALUES (?, ?, ?)
                                """)
                        .params(patient.accountId(), patient.patientId(), SELF_REGISTRATION)
                        .update();
                database.sql("""
                                INSERT INTO email_verifications
                                    (account_id, email, token_hash, expires_at)
                                VALUES (?, ?, ?, ?)
                                """)
                        .params(patient.accountId(), patient.email(), patient.tokenHash(),
                                Timestamp.from(patient.expiresAt()))
                        .update();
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
    public Optional<EmailVerification> findVerification(String tokenHash) {
        return run(() -> database.sql("""
                        SELECT v.account_id, a.username, v.email, v.expires_at, v.verified_at
                        FROM email_verifications v
                        JOIN app_accounts a ON a.id = v.account_id
                        WHERE v.token_hash = ?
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
            database.sql("""
                            UPDATE app_accounts SET status = 'ACTIVE', updated_at = now()
                            WHERE id = ? AND status = 'PENDING'
                            """)
                    .param(accountId)
                    .update();
            outbox.insert(activated);
            return true;
        })));
    }

    private static <T> T run(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException e) {
            throw new AccountStoreUnavailableException(e);
        }
    }
}
