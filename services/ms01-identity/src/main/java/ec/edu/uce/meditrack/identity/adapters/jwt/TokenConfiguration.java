package ec.edu.uce.meditrack.identity.adapters.jwt;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the token issuer and the published keys. The keys are loaded once, when the service starts. */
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

    /** Public halves only: the current key first, then the one that is being retired. */
    @Bean
    JWKSet publishedKeys(RSAKey tokenSigningKey, TokenProperties properties) {
        List<JWK> keys = new ArrayList<>();
        keys.add(tokenSigningKey.toPublicJWK());
        SigningKeys.loadPrevious(properties)
                .filter(previous -> !previous.getKeyID().equals(tokenSigningKey.getKeyID()))
                .ifPresent(keys::add);
        return new JWKSet(keys);
    }

    @Bean
    JwksController jwksController(JWKSet publishedKeys) {
        return new JwksController(publishedKeys);
    }
}
