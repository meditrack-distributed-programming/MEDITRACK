package ec.edu.uce.meditrack.identity.adapters.ldap;

import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.ldap.core.support.LdapContextSource;

/** Builds the directory adapter. No connection is opened until somebody signs in. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({DirectoryProperties.class, RegistrarProperties.class})
class LdapDirectoryConfiguration {

    @Bean
    LdapContextSource directoryContextSource(DirectoryProperties properties) {
        DirectorySocketFactory.trust(properties.caCertificate());

        LdapContextSource contextSource = new LdapContextSource();
        contextSource.setUrl(properties.url().toString());
        // Every sign-in uses its own connection, authenticated as that user
        contextSource.setPooled(false);
        contextSource.setBaseEnvironmentProperties(Map.of(
                "com.sun.jndi.ldap.connect.timeout",
                Long.toString(properties.connectTimeout().toMillis()),
                "com.sun.jndi.ldap.read.timeout",
                Long.toString(properties.readTimeout().toMillis()),
                "java.naming.ldap.factory.socket",
                DirectorySocketFactory.class.getName(),
                "java.naming.ldap.attributes.binary",
                "objectGUID"));
        return contextSource;
    }

    /** The sign-in reaches the directory through its circuit breaker. */
    @Bean
    DirectoryPort directoryPort(LdapContextSource directoryContextSource,
            DirectoryProperties properties, CircuitBreakerRegistry breakers,
            CircuitBreakerProperties breakerSettings) {
        return new ResilientDirectoryPort(
                new LdapDirectoryAdapter(directoryContextSource, properties),
                ResilientDirectoryPort.breaker(breakers, breakerSettings));
    }

    /** The registration reaches the directory through its own circuit breaker. */
    @Bean
    DirectoryProvisioningPort directoryProvisioningPort(LdapContextSource directoryContextSource,
            DirectoryProperties properties, RegistrarProperties registrar,
            CircuitBreakerRegistry breakers, CircuitBreakerProperties breakerSettings) {
        return new ResilientProvisioningPort(
                new LdapProvisioningAdapter(directoryContextSource, properties, registrar),
                ResilientProvisioningPort.breaker(breakers, breakerSettings));
    }
}
