package ec.edu.uce.meditrack.referrals.adapters.scheduling;

import ec.edu.uce.meditrack.referrals.ports.in.RaiseOverdueAlerts;
import ec.edu.uce.meditrack.referrals.ports.in.RelayOutbox;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on the timers and creates the two tasks that use them. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfiguration {

    @Bean
    OutboxRelayScheduler outboxRelayScheduler(RelayOutbox relay) {
        return new OutboxRelayScheduler(relay);
    }

    /**
     * The detector of overdue receipts. The SRS gives this job to MS-03 only until MS-05 exists:
     * {@code RECEIPT_OVERDUE_ENABLED=false} turns it off once MS-05 raises the alerts.
     */
    @Bean
    @ConditionalOnProperty(name = "meditrack.overdue.enabled", havingValue = "true", matchIfMissing = true)
    OverdueScheduler overdueScheduler(RaiseOverdueAlerts alerts) {
        return new OverdueScheduler(alerts);
    }
}
