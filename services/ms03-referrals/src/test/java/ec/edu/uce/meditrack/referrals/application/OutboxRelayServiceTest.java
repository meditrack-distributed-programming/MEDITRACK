package ec.edu.uce.meditrack.referrals.application;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.referrals.ports.out.EventDeliveryException;
import ec.edu.uce.meditrack.referrals.ports.out.EventPublisher;
import ec.edu.uce.meditrack.referrals.ports.out.OutboxRelayStore;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** The rules of the relay: what it marks, when it retries and when it gives up. */
class OutboxRelayServiceTest {

    private final FakeStore store = new FakeStore();
    private final FakePublisher publisher = new FakePublisher();
    private final OutboxRelayService relay =
            new OutboxRelayService(store, publisher, Supplier::get, Clock.fixed(T0, ZoneOffset.UTC));

    @Test
    void publishesTheDueEventsAndMarksThemPublished() {
        PendingEvent event = event(0);
        store.due.add(event);

        int published = relay.relayDue();

        assertThat(published).isEqualTo(1);
        assertThat(publisher.sent).containsExactly(event);
        assertThat(store.published).containsExactly(event.id());
    }

    @Test
    void aFailedEventWaitsLongerEachTimeAndTheNextOnesStillGoOut() {
        PendingEvent failing = event(2);
        PendingEvent healthy = event(0);
        store.due.add(failing);
        store.due.add(healthy);
        publisher.failFor = failing.id();

        int published = relay.relayDue();

        assertThat(published).isEqualTo(1);
        // The third failure waits 20 seconds (5 s, 10 s, 20 s) and the event is not given up
        assertThat(store.failed).hasSize(1);
        assertThat(store.failed.get(0).nextAttemptAt()).isEqualTo(T0.plus(Duration.ofSeconds(20)));
        assertThat(store.failed.get(0).giveUp()).isFalse();
        assertThat(store.published).containsExactly(healthy.id());
    }

    @Test
    void theTenthFailureGivesTheEventUpAndTheWaitNeverPassesFifteenMinutes() {
        PendingEvent last = event(OutboxRelayService.MAX_ATTEMPTS - 1);
        store.due.add(last);
        publisher.failFor = last.id();

        relay.relayDue();

        assertThat(store.failed.get(0).giveUp()).isTrue();
        assertThat(OutboxRelayService.delayAfter(30)).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void doesNothingWhileKafkaIsNotEnabled() {
        store.due.add(event(0));
        publisher.enabled = false;

        assertThat(relay.relayDue()).isZero();
        assertThat(publisher.sent).isEmpty();
        assertThat(store.failed).isEmpty();
    }

    private static PendingEvent event(int attempts) {
        return new PendingEvent(UUID.randomUUID(), UUID.randomUUID(), "ReferralSubmitted", "{}", attempts);
    }

    private record Failure(UUID id, int attempts, Instant nextAttemptAt, boolean giveUp) {}

    private static final class FakeStore implements OutboxRelayStore {
        final List<PendingEvent> due = new ArrayList<>();
        final List<UUID> published = new ArrayList<>();
        final List<Failure> failed = new ArrayList<>();

        @Override
        public boolean claimRound() {
            return true;
        }

        @Override
        public List<PendingEvent> findDue(Instant now, int limit) {
            return due;
        }

        @Override
        public void markPublished(UUID eventId, Instant publishedAt) {
            published.add(eventId);
        }

        @Override
        public void markFailed(
                UUID eventId, int attempts, Instant nextAttemptAt, boolean giveUp, String reason) {
            failed.add(new Failure(eventId, attempts, nextAttemptAt, giveUp));
        }
    }

    private static final class FakePublisher implements EventPublisher {
        final List<PendingEvent> sent = new ArrayList<>();
        boolean enabled = true;
        UUID failFor;

        @Override
        public boolean enabled() {
            return enabled;
        }

        @Override
        public void publish(PendingEvent event) {
            if (event.id().equals(failFor)) {
                throw new EventDeliveryException("Kafka did not confirm the event", null);
            }
            sent.add(event);
        }
    }
}
