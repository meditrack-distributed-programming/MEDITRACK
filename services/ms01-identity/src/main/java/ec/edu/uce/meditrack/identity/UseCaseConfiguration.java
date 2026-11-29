package ec.edu.uce.meditrack.identity;

import ec.edu.uce.meditrack.identity.application.SignInService;
import ec.edu.uce.meditrack.identity.ports.in.SignInUseCase;
import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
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
}
