package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.identity.domain.EventDeliveryException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import ec.edu.uce.meditrack.identity.ports.out.OutboxPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The relay of the outbox: delivery, retries with backoff, and giving up. */
class OutboxRelayServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");

    private final List<OutboxEvent> pending = new ArrayList<>();
    private final Map<UUID, Object[]> failed = new HashMap<>();
    private final List<UUID> delivered = new ArrayList<>();
    private final List<OutboxEvent> received = new ArrayList<>();
    private boolean receiverUp = true;
    private boolean configured = true;

    private final OutboxPort outbox = new OutboxPort() {
        @Override
        public List<OutboxEvent> findDue(Instant now, int limit) {
            return List.copyOf(pending);
        }

        @Override
        public void markDelivered(UUID eventId, Instant deliveredAt) {
            delivered.add(eventId);
        }

        @Override
        public void markFailed(
                UUID eventId, int attempts, Instant next, boolean giveUp, String reason) {
            failed.put(eventId, new Object[] {attempts, next, giveUp, reason});
        }
    };

    private final EventPublisherPort publisher = new EventPublisherPort() {
        @Override
        public boolean enabled() {
            return configured;
        }

        @Override
        public void publish(OutboxEvent event) {
            if (!receiverUp) {
                throw new EventDeliveryException("HTTP 503");
            }
            received.add(event);
        }
    };

    private final OutboxRelayService relay =
            new OutboxRelayService(outbox, publisher, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void deliversTheDueEventsAndMarksThem() {
        OutboxEvent first = event(0);
        OutboxEvent second = event(0);
        pending.addAll(List.of(first, second));

        assertThat(relay.relayDue()).isEqualTo(2);
        assertThat(received).containsExactly(first, second);
        assertThat(delivered).containsExactly(first.id(), second.id());
    }

    @Test
    void schedulesAnotherAttemptWhenTheReceiverFails() {
        receiverUp = false;
        OutboxEvent event = event(0);
        pending.add(event);

        assertThat(relay.relayDue()).isZero();
        Object[] failure = failed.get(event.id());
        assertThat(failure[0]).isEqualTo(1);
        assertThat(failure[1]).isEqualTo(NOW.plusSeconds(5));
        assertThat(failure[2]).isEqualTo(false);
        assertThat(failure[3]).isEqualTo("HTTP 503");
        assertThat(delivered).isEmpty();
    }

    @Test
    void givesUpAfterTheLastAttempt() {
        receiverUp = false;
        OutboxEvent event = event(OutboxRelayService.MAX_ATTEMPTS - 1);
        pending.add(event);

        relay.relayDue();

        assertThat(failed.get(event.id())[2]).isEqualTo(true);
    }

    @Test
    void doublesTheWaitUpToFifteenMinutes() {
        assertThat(OutboxRelayService.delayAfter(1)).isEqualTo(Duration.ofSeconds(5));
        assertThat(OutboxRelayService.delayAfter(2)).isEqualTo(Duration.ofSeconds(10));
        assertThat(OutboxRelayService.delayAfter(4)).isEqualTo(Duration.ofSeconds(40));
        assertThat(OutboxRelayService.delayAfter(9)).isEqualTo(Duration.ofMinutes(15));
        assertThat(OutboxRelayService.delayAfter(60)).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void keepsTheEventsWhenNoReceiverIsConfigured() {
        configured = false;
        pending.add(event(0));

        assertThat(relay.relayDue()).isZero();
        assertThat(received).isEmpty();
        assertThat(failed).isEmpty();
    }

    @Test
    void stopsTheRoundWithoutSpendingAttemptsWhenTheReceiverIsReportedDown() {
        OutboxEvent first = event(0);
        OutboxEvent second = event(0);
        OutboxEvent third = event(0);
        pending.addAll(List.of(first, second, third));
        // Like a circuit breaker that opens on the first failure
        EventPublisherPort opensOnFailure = new EventPublisherPort() {
            private boolean open;

            @Override
            public boolean enabled() {
                return !open;
            }

            @Override
            public void publish(OutboxEvent event) {
                open = true;
                throw new EventDeliveryException("HTTP 503");
            }
        };

        new OutboxRelayService(outbox, opensOnFailure, Clock.fixed(NOW, ZoneOffset.UTC)).relayDue();

        assertThat(failed).containsOnlyKeys(first.id());
        assertThat(delivered).isEmpty();
    }

    private static OutboxEvent event(int attempts) {
        return new OutboxEvent(UUID.randomUUID(), OutboxEvent.PATIENT_REGISTERED, UUID.randomUUID(),
                Map.of("username", "patient.ana"), NOW, attempts);
    }
}
