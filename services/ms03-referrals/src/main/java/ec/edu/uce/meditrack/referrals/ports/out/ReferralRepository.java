package ec.edu.uce.meditrack.referrals.ports.out;

import ec.edu.uce.meditrack.referrals.domain.Referral;
import java.util.Optional;
import java.util.UUID;

/**
 * Where referrals are stored. The use cases read a referral, ask it to change and save the result.
 *
 * <p>Two people may change the same referral at the same time. Each read returns the lock version
 * of what was read; a save only succeeds if nobody saved in between, otherwise {@link
 * ReferralConflictException}. The store keeps the history append-only.
 */
public interface ReferralRepository {

    /**
     * Stores a referral that does not exist yet, with its first history entry.
     *
     * @throws ReferralConflictException if a referral with that id already exists
     * @throws ReferralStoreUnavailableException if the database does not answer
     */
    void add(Referral referral);

    /**
     * Reads a referral with its whole history.
     *
     * @throws ReferralStoreUnavailableException if the database does not answer
     */
    Optional<StoredReferral> findById(UUID id);

    /**
     * Saves the new state of a referral that was read before, and the history entries it gained.
     *
     * @param changed the referral after the action; its history only grew
     * @param readLockVersion the lock version returned when the referral was read
     * @throws ReferralConflictException if somebody else changed the referral after it was read
     * @throws ReferralStoreUnavailableException if the database does not answer
     */
    void update(Referral changed, long readLockVersion);
}
