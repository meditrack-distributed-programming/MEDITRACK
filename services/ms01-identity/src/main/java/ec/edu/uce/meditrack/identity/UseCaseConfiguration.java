package ec.edu.uce.meditrack.identity;

import ec.edu.uce.meditrack.identity.application.OutboxRelayService;
import ec.edu.uce.meditrack.identity.application.RegisterPatientService;
import ec.edu.uce.meditrack.identity.application.VerificationTokens;
import ec.edu.uce.meditrack.identity.application.VerifyEmailService;
import ec.edu.uce.meditrack.identity.ports.in.RegisterPatientUseCase;
import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import ec.edu.uce.meditrack.identity.ports.in.VerifyEmailUseCase;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import ec.edu.uce.meditrack.identity.ports.out.OutboxPort;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import ec.edu.uce.meditrack.identity.application.RegisterServiceClientService;
import ec.edu.uce.meditrack.identity.application.ServiceTokenService;
import ec.edu.uce.meditrack.identity.application.SignInService;
import ec.edu.uce.meditrack.identity.ports.in.IssueServiceTokenUseCase;
import ec.edu.uce.meditrack.identity.ports.in.RegisterServiceClientUseCase;
import ec.edu.uce.meditrack.identity.ports.in.SignInUseCase;
import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import ec.edu.uce.meditrack.identity.ports.out.SecretHasherPort;
import ec.edu.uce.meditrack.identity.ports.out.ServiceClientRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.ServiceTokenIssuerPort;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Connects the use cases, which are plain Java, with the adapters that implement their ports. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfiguration {

    @Bean
    SignInUseCase signInUseCase(
            DirectoryPort directory, AccountRepositoryPort accounts, TokenIssuerPort tokens) {
        return new SignInService(directory, accounts, tokens);
    }

    @Bean
    IssueServiceTokenUseCase issueServiceTokenUseCase(ServiceClientRepositoryPort clients,
            SecretHasherPort hasher, ServiceTokenIssuerPort tokens) {
        return new ServiceTokenService(clients, hasher, tokens);
    }

    @Bean
    RegisterPatientUseCase registerPatientUseCase(DirectoryProvisioningPort directory,
            RegistrationRepositoryPort registrations,
            @Value("${meditrack.registration.verification-url}") URI verificationUrl,
            @Value("${meditrack.registration.link-lifetime:24h}") Duration linkLifetime) {
        return new RegisterPatientService(directory, registrations, new VerificationTokens(),
                verificationUrl, linkLifetime, Clock.systemUTC());
    }

    @Bean
    VerifyEmailUseCase verifyEmailUseCase(RegistrationRepositoryPort registrations) {
        return new VerifyEmailService(registrations, Clock.systemUTC());
    }

    @Bean
    RelayOutboxUseCase relayOutboxUseCase(OutboxPort outbox, EventPublisherPort publisher) {
        return new OutboxRelayService(outbox, publisher, Clock.systemUTC());
    }

    @Bean
    RegisterServiceClientUseCase registerServiceClientUseCase(
            ServiceClientRepositoryPort clients, SecretHasherPort hasher) {
        return new RegisterServiceClientService(clients, hasher);
    }
}
