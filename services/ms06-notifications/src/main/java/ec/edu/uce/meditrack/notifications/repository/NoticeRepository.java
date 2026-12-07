package ec.edu.uce.meditrack.notifications.repository;

import ec.edu.uce.meditrack.notifications.model.IdempotencyGuard;
import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.model.NoticeStoreUnavailableException;
import java.time.Instant;
import java.util.Optional;

/**
 * Where the notices are kept. Every operation names the recipient, so one person cannot reach the
 * notices of another.
 *
 * <p>Implemented by {@link DynamoDbNoticeRepository} and decorated by {@link
 * ResilientNoticeRepository}; the service only knows this interface, so neither of them changes it.
 * Every operation throws {@link NoticeStoreUnavailableException} when the store cannot be reached.
 */
public interface NoticeRepository {

    /**
     * Returns the notices of a person, newest first.
     *
     * @param limit largest number of notices in the page
     * @param afterId identifier of the last notice already received, or {@code null} to start
     */
    NoticePage findByRecipient(String recipientId, int limit, String afterId);

    /**
     * Marks a notice as read. The first date is kept when the notice was already read.
     *
     * @return the notice, or empty when this person has no notice with that identifier
     */
    Optional<Notice> markAsRead(String recipientId, String noticeId, Instant readAt);

    /**
     * Stores a notice together with the guard of its idempotency key.
     *
     * @return {@code false} when nothing was written, because the guard already exists or another
     *     request with the same key was being written at the same moment
     */
    boolean insertOnce(Notice notice, String idempotencyKey, String fingerprint);

    /** The guard of an idempotency key of a recipient, read with strong consistency. */
    Optional<IdempotencyGuard> findGuard(String recipientId, String idempotencyKey);

    /** One notice of a recipient, read with strong consistency. */
    Optional<Notice> findById(String recipientId, String noticeId);
}
