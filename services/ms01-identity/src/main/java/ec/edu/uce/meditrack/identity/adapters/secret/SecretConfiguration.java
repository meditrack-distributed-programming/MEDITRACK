package ec.edu.uce.meditrack.identity.adapters.secret;

import ec.edu.uce.meditrack.identity.ports.out.SecretHasherPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the secret hashing adapter. */
@Configuration(proxyBeanMethods = false)
class SecretConfiguration {

    @Bean
    SecretHasherPort secretHasherPort() {
        return new BcryptSecretHasher();
    }
}
