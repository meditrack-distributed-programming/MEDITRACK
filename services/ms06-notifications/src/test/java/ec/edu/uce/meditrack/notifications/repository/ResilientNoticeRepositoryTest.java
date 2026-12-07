package ec.edu.uce.meditrack.notifications.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.notifications.model.IdempotencyGuard;
import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.model.NoticeStoreUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig.SlidingWindowType;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The circuit breaker in front of the notice store, with a fake store and the agreed values. */
class ResilientNoticeRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final Notice NOTICE =
            new Notice("n1", "patient01", "REMINDER", "Title", "Message", NOW, null);
    // The agreed values, except the open time: long enough to check the open state, short enough
    // not to wait 30 s for the recovery
    private static final Duration WAIT_IN_OPEN = Duration.ofSeconds(1);

    private FakeStore store;
    private CircuitBreaker breaker;
    private ResilientNoticeRepository notices;

    @BeforeEach
    void setUp() {
        store = new FakeStore();
        CircuitBreakerConfig.Builder settings = CircuitBreakerConfig.custom()
                .slidingWindowType(SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .slowCallRateThreshold(50)
                .slowCallDurationThreshold(Duration.ofSeconds(2))
                .waitDurationInOpenState(WAIT_IN_OPEN)
                .permittedNumberOfCallsInHalfOpenState(3);
        breaker = ResilientNoticeRepository.breaker(CircuitBreakerRegistry.ofDefaults(), settings);
        notices = new ResilientNoticeRepository(store, breaker);
    }

    @Test
    void passesTheAnswersOfTheStoreThrough() {
        assertThat(notices.findByRecipient("patient01", 20, null).notices()).containsExactly(NOTICE);
        assertThat(notices.findById("patient01", "n1")).contains(NOTICE);
        assertThat(notices.insertOnce(NOTICE, "key-1", "hash")).isTrue();
        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void opensWhenHalfOfTheLastTenCallsFindTheStoreDown() {
        listWith(false, 5);
        listWith(true, 5);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    @Test
    void staysClosedBelowTheFailureRate() {
        listWith(false, 6);
        listWith(true, 4);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void expectedAnswersAreNotFailures() {
        // No such notice, and an idempotency key already used: normal answers of the store
        store.empty = true;
        for (int i = 0; i < 20; i++) {
            assertThat(notices.markAsRead("patient01", "missing", NOW)).isEmpty();
            assertThat(notices.findGuard("patient01", "key-1")).isEmpty();
            assertThat(notices.insertOnce(NOTICE, "key-1", "hash")).isFalse();
        }

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void whileOpenItFailsAtOnceWithoutCallingTheStore() {
        listWith(true, 10);
        int callsBefore = store.calls;

        assertThatThrownBy(() -> notices.insertOnce(NOTICE, "key-1", "hash"))
                .isInstanceOf(NoticeStoreUnavailableException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(store.calls).isEqualTo(callsBefore);
    }

    @Test
    void closesAgainWhenTheTestCallsSucceedAfterTheWait() throws InterruptedException {
        listWith(true, 10);
        Thread.sleep(WAIT_IN_OPEN.toMillis() + 200);

        listWith(false, 1);
        assertThat(breaker.getState()).isEqualTo(State.HALF_OPEN);
        listWith(false, 2);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void opensAgainWhenTheTestCallsFail() throws InterruptedException {
        listWith(true, 10);
        Thread.sleep(WAIT_IN_OPEN.toMillis() + 200);

        listWith(true, 3);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    private void listWith(boolean storeDown, int times) {
        store.down = storeDown;
        for (int i = 0; i < times; i++) {
            try {
                notices.findByRecipient("patient01", 20, null);
            } catch (NoticeStoreUnavailableException expected) {
                // Counted by the breaker
            }
        }
    }

    /** Answers like DynamoDB, or fails like an unreachable DynamoDB. */
    private static final class FakeStore implements NoticeRepository {

        private boolean down;
        private boolean empty;
        private int calls;

        @Override
        public NoticePage findByRecipient(String recipientId, int limit, String afterId) {
            answer();
            return new NoticePage(empty ? List.of() : List.of(NOTICE), null);
        }

        @Override
        public Optional<Notice> markAsRead(String recipientId, String noticeId, Instant readAt) {
            answer();
            return empty ? Optional.empty() : Optional.of(NOTICE);
        }

        @Override
        public boolean insertOnce(Notice notice, String idempotencyKey, String fingerprint) {
            answer();
            return !empty;
        }

        @Override
        public Optional<IdempotencyGuard> findGuard(String recipientId, String idempotencyKey) {
            answer();
            return empty ? Optional.empty() : Optional.of(new IdempotencyGuard("n1", "hash"));
        }

        @Override
        public Optional<Notice> findById(String recipientId, String noticeId) {
            answer();
            return empty ? Optional.empty() : Optional.of(NOTICE);
        }

        private void answer() {
            calls++;
            if (down) {
                throw new NoticeStoreUnavailableException(new IllegalStateException("down"));
            }
        }
    }
}
