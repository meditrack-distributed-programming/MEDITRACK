package ec.edu.uce.meditrack.identity.adapters.messaging;

import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs the relay at a fixed pause between rounds, one round at a time. */
class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final RelayOutboxUseCase relay;

    OutboxRelayScheduler(RelayOutboxUseCase relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${meditrack.outbox.webhook.poll-interval:5s}")
    void relay() {
        try {
            int delivered = relay.relayDue();
            if (delivered > 0) {
                log.atInfo()
                        .addKeyValue("event", "outbox_delivered")
                        .addKeyValue("count", delivered)
                        .log("Outbox events delivered");
            }
        } catch (RuntimeException e) {
            // The next round tries again; the events stay in the outbox
            log.atWarn()
                    .addKeyValue("event", "outbox_relay_failed")
                    .addKeyValue("error", e.getClass().getSimpleName())
                    .log("Outbox relay round failed");
        }
    }
}
