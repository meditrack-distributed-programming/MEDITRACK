package ec.edu.uce.meditrack.tracking.adapters.scheduling;

import ec.edu.uce.meditrack.tracking.ports.in.CheckDeadlines;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on the timer and creates the task that uses it. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfiguration {

    @Bean
    DeadlineScheduler deadlineScheduler(CheckDeadlines checkDeadlines) {
        return new DeadlineScheduler(checkDeadlines);
    }
}
