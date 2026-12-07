package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.RefreshTokenRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.ServiceClientRepositoryPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Builds the persistence adapter. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfiguration {

    @Bean
    AccountRepositoryPort accountRepositoryPort(JdbcClient database) {
        return new JdbcAccountRepository(database);
    }

    @Bean
    RefreshTokenRepositoryPort refreshTokenRepositoryPort(JdbcClient database) {
        return new JdbcRefreshTokenRepository(database);
    }

    @Bean
    ServiceClientRepositoryPort serviceClientRepositoryPort(JdbcClient database) {
        return new JdbcServiceClientRepository(database);
    }

    @Bean
    JdbcOutboxRepository outboxRepository(JdbcClient database, JsonMapper jsonMapper) {
        return new JdbcOutboxRepository(database, jsonMapper);
    }

    @Bean
    RegistrationRepositoryPort registrationRepositoryPort(JdbcClient database,
            PlatformTransactionManager transactionManager, JdbcOutboxRepository outbox) {
        return new JdbcRegistrationRepository(
                database, new TransactionTemplate(transactionManager), outbox);
    }
}
