package ec.edu.uce.meditrack.referrals.adapters.scheduling;

import ec.edu.uce.meditrack.referrals.ports.in.RaiseOverdueAlerts;
import ec.edu.uce.meditrack.referrals.ports.in.RelayOutbox;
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

    @Bean
    OverdueScheduler overdueScheduler(RaiseOverdueAlerts alerts) {
        return new OverdueScheduler(alerts);
    }
}
