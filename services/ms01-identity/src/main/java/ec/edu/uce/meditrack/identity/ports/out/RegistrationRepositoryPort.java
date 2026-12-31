package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.EmailVerification;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Pending patient accounts and their verifications. Every change that produces an event stores the
 * event in the same transaction. Operations throw {@link
 * ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException} if the store cannot answer.
 */
public interface RegistrationRepositoryPort {

    boolean usernameExists(String username);

    /**
     * Stores the pending patient with its verification and the event, all or nothing. The role and
     * the patient id are kept by the directory.
     *
     * @throws ec.edu.uce.meditrack.identity.domain.UsernameTakenException if another registration
     *     took the name a moment ago
     */
    void savePending(PendingPatient patient, OutboxEvent registered);

    /**
     * Stores a registration that failed and whose undoing is left to the cleanup of expired
     * registrations. The patient comes already expired and no event is stored, so no email is sent.
     * Its user name stays taken until the cleanup removes it.
     */
    void saveForCleanup(PendingPatient patient);

    Optional<EmailVerification> findVerification(String tokenHash);

    /**
     * Marks the verification as used and stores the event, all or nothing.
     *
     * @return {@code false} when the verification was used by another request in the meantime
     */
    boolean activate(UUID accountId, Instant verifiedAt, OutboxEvent activated);

    /**
     * The registrations whose link expired before {@code now} without being opened, oldest first.
     * Verified registrations are never returned, and the synthetic users are not in this store.
     */
    List<PendingPatient> findExpiredUnverified(Instant now, int limit);

    /** Removes a pending registration that was never verified; the last step of its cleanup. */
    void deleteUnverified(UUID accountId);
}
