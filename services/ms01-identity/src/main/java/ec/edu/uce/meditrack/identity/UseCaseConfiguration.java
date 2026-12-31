package ec.edu.uce.meditrack.identity;

import ec.edu.uce.meditrack.identity.application.CleanExpiredRegistrationsService;
import ec.edu.uce.meditrack.identity.application.OutboxRelayService;
import ec.edu.uce.meditrack.identity.application.RegisterPatientService;
import ec.edu.uce.meditrack.identity.application.VerificationTokens;
import ec.edu.uce.meditrack.identity.application.VerifyEmailService;
import ec.edu.uce.meditrack.identity.ports.in.CleanExpiredRegistrationsUseCase;
import ec.edu.uce.meditrack.identity.ports.in.RegisterPatientUseCase;
import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import ec.edu.uce.meditrack.identity.ports.in.VerifyEmailUseCase;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import ec.edu.uce.meditrack.identity.ports.out.OutboxPort;
import ec.edu.uce.meditrack.identity.ports.out.PatientRegistryPort;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Connects the use cases, which are plain Java, with the adapters that implement their ports. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfiguration {

    @Bean
    RegisterPatientUseCase registerPatientUseCase(DirectoryProvisioningPort directory,
            PatientRegistryPort profiles, RegistrationRepositoryPort registrations,
            @Value("${meditrack.registration.verification-url}") URI verificationUrl,
            @Value("${meditrack.registration.link-lifetime:24h}") Duration linkLifetime) {
        return new RegisterPatientService(directory, profiles, registrations,
                new VerificationTokens(), verificationUrl, linkLifetime, Clock.systemUTC());
    }

    @Bean
    CleanExpiredRegistrationsUseCase cleanExpiredRegistrationsUseCase(
            DirectoryProvisioningPort directory, PatientRegistryPort profiles,
            RegistrationRepositoryPort registrations) {
        return new CleanExpiredRegistrationsService(directory, profiles, registrations,
                Clock.systemUTC());
    }

    @Bean
    VerifyEmailUseCase verifyEmailUseCase(DirectoryProvisioningPort directory,
            RegistrationRepositoryPort registrations) {
        return new VerifyEmailService(directory, registrations, Clock.systemUTC());
    }

    @Bean
    RelayOutboxUseCase relayOutboxUseCase(OutboxPort outbox, EventPublisherPort publisher) {
        return new OutboxRelayService(outbox, publisher, Clock.systemUTC());
    }
}
