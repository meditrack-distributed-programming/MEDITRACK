package ec.edu.uce.meditrack.notifications.repository;

import ec.edu.uce.meditrack.notifications.model.IdempotencyGuard;
import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.model.NoticeStoreUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Puts a circuit breaker in front of the notice store. It implements the same interface, so the
 * service does not change (open/closed principle).
 *
 * <p>Only an unreachable or slow store counts as a failure. The expected answers (no such notice,
 * idempotency key already used) are normal results and are counted as successes. While the breaker
 * is open DynamoDB is not called and every operation fails at once with {@link
 * NoticeStoreUnavailableException} (HTTP 503). There is no retry here: the AWS SDK already retries
 * each call, and the writes are idempotent through their conditional write.
 */
public final class ResilientNoticeRepository implements NoticeRepository {

    public static final String BREAKER_NAME = "notice-store";

    private final NoticeRepository notices;
    private final CircuitBreaker breaker;

    public ResilientNoticeRepository(NoticeRepository notices, CircuitBreaker breaker) {
        this.notices = Objects.requireNonNull(notices);
        this.breaker = Objects.requireNonNull(breaker);
    }

    /**
     * Creates (or returns) the breaker of the store.
     *
     * @param settings the values shared by every breaker of the service; this method adds the
     *     failures that apply to the store
     */
    public static CircuitBreaker breaker(
            CircuitBreakerRegistry registry, CircuitBreakerConfig.Builder settings) {
        CircuitBreakerConfig config = settings
                .recordExceptions(NoticeStoreUnavailableException.class)
                .build();
        return registry.circuitBreaker(BREAKER_NAME, config);
    }

    @Override
    public NoticePage findByRecipient(String recipientId, int limit, String afterId) {
        return guarded(() -> notices.findByRecipient(recipientId, limit, afterId));
    }

    @Override
    public Optional<Notice> markAsRead(String recipientId, String noticeId, Instant readAt) {
        return guarded(() -> notices.markAsRead(recipientId, noticeId, readAt));
    }

    @Override
    public boolean insertOnce(Notice notice, String idempotencyKey, String fingerprint) {
        return guarded(() -> notices.insertOnce(notice, idempotencyKey, fingerprint));
    }

    @Override
    public Optional<IdempotencyGuard> findGuard(String recipientId, String idempotencyKey) {
        return guarded(() -> notices.findGuard(recipientId, idempotencyKey));
    }

    @Override
    public Optional<Notice> findById(String recipientId, String noticeId) {
        return guarded(() -> notices.findById(recipientId, noticeId));
    }

    private <T> T guarded(Supplier<T> operation) {
        try {
            return breaker.executeSupplier(operation);
        } catch (CallNotPermittedException e) {
            throw new NoticeStoreUnavailableException(e);
        }
    }
}
