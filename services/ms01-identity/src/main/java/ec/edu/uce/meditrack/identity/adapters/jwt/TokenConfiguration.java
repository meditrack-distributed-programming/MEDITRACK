package ec.edu.uce.meditrack.identity.adapters.jwt;

import com.nimbusds.jose.jwk.RSAKey;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the token issuer. The signing key is loaded once, when the service starts. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenProperties.class)
class TokenConfiguration {

    @Bean
    RSAKey tokenSigningKey(TokenProperties properties) {
        return SigningKeys.load(properties);
    }

    @Bean
    TokenIssuerPort tokenIssuerPort(RSAKey tokenSigningKey, TokenProperties properties) {
        return new RsaTokenIssuer(tokenSigningKey, properties, Clock.systemUTC());
    }
}
