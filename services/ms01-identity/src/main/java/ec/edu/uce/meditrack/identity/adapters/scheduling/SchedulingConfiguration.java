package ec.edu.uce.meditrack.identity.adapters.scheduling;

import ec.edu.uce.meditrack.identity.ports.in.CleanExpiredRegistrationsUseCase;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Schedules the cleanup of expired registrations. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfiguration {

    @Bean
    RegistrationCleanupScheduler registrationCleanupScheduler(
            CleanExpiredRegistrationsUseCase cleanup) {
        return new RegistrationCleanupScheduler(cleanup);
    }
}
