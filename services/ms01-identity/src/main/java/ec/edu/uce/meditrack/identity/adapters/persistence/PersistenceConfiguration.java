package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.ServiceClientRepositoryPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Builds the persistence adapter. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfiguration {

    @Bean
    AccountRepositoryPort accountRepositoryPort(JdbcClient database) {
        return new JdbcAccountRepository(database);
    }

    @Bean
    ServiceClientRepositoryPort serviceClientRepositoryPort(JdbcClient database) {
        return new JdbcServiceClientRepository(database);
    }
}
