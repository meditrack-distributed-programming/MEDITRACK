package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.EmailVerification;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import java.time.Instant;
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
     * Stores the account with the {@code PATIENT} role, its patient link, its verification and the
     * event, all or nothing.
     *
     * @throws ec.edu.uce.meditrack.identity.domain.UsernameTakenException if another registration
     *     took the name a moment ago
     */
    void savePending(PendingPatient patient, OutboxEvent registered);

    Optional<EmailVerification> findVerification(String tokenHash);

    /**
     * Marks the verification as used, activates the account and stores the event, all or nothing.
     *
     * @return {@code false} when the verification was used by another request in the meantime
     */
    boolean activate(UUID accountId, Instant verifiedAt, OutboxEvent activated);
}
