package ec.edu.uce.meditrack.referrals.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import ec.edu.uce.meditrack.referrals.ports.out.OutboxRelayStore;
import ec.edu.uce.meditrack.referrals.ports.out.PendingEvent;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** What the relay reads from the outbox, with a real PostgreSQL. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class OutboxRelayStoreTest {

    @Autowired
    private OutboxRelayStore store;

    @Autowired
    private UnitOfWork unitOfWork;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aReferralOffersOnlyItsOldestEventUntilThatOneIsPublishedOrGivenUp() {
        UUID referral = UUID.randomUUID();
        UUID first = addEvent(referral, "ReferralSubmitted", 1);
        UUID second = addEvent(referral, "ReferralReceived", 1);

        assertThat(dueOf(referral)).containsExactly(first);

        store.markPublished(first, Instant.now());
        assertThat(dueOf(referral)).containsExactly(second);

        store.markFailed(second, 10, Instant.now(), true, "Kafka did not confirm the event");
        assertThat(dueOf(referral)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT last_error FROM outbox_events WHERE id = ?", String.class,
                second)).isEqualTo("Kafka did not confirm the event");
    }

    @Test
    void onlyOneRoundCanRelayAtATime() {
        Boolean other = unitOfWork.run(() -> {
            boolean mine = store.claimRound();
            // Another transaction, like the one of a second task, asks while this one holds the right
            Boolean theirs = CompletableFuture.supplyAsync(() -> unitOfWork.run(store::claimRound)).join();
            assertThat(mine).isTrue();
            return theirs;
        });

        assertThat(other).isFalse();
        // When the first transaction ends the right is free again
        assertThat(unitOfWork.run(store::claimRound)).isTrue();
    }

    private List<UUID> dueOf(UUID referral) {
        // A few minutes ahead, so a small difference between the clocks of Docker and the test does not matter
        return store.findDue(Instant.now().plusSeconds(300), 1000).stream()
                .filter(event -> event.aggregateId().equals(referral))
                .map(PendingEvent::id)
                .toList();
    }

    private UUID addEvent(UUID referral, String type, int version) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO outbox_events (id, aggregate_id, event_type, version, correlation_id, "
                + "payload) VALUES (?, ?, ?, ?, 'corr-1', '{}'::jsonb)", id, referral, type, version);
        return id;
    }
}
