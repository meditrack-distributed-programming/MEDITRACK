package ec.edu.uce.meditrack.referrals.adapters.scheduling;

import ec.edu.uce.meditrack.referrals.ports.in.RelayOutbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs the relay at a fixed pause between rounds, one round at a time. */
class OutboxRelayScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayScheduler.class);

    private final RelayOutbox relay;

    OutboxRelayScheduler(RelayOutbox relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${meditrack.outbox.poll-interval:2s}")
    void relay() {
        try {
            int published = relay.relayDue();
            if (published > 0) {
                log.atInfo()
                        .addKeyValue("event", "outbox_published")
                        .addKeyValue("count", published)
                        .log("Outbox events published");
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
