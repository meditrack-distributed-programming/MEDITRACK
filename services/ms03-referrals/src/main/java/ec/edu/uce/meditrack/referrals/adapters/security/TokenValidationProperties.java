package ec.edu.uce.meditrack.referrals.adapters.security;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How MS-03 checks the access tokens of the realm {@code meditrack} of Keycloak, the only issuer.
 *
 * @param jwksUri address of the public keys of the realm
 * @param issuer expected {@code iss} claim (the address of the realm as the clients see it)
 * @param audience value that the {@code aud} claim must contain
 * @param connectTimeout time limit to connect when the keys are downloaded
 * @param readTimeout time limit to receive the keys
 */
@ConfigurationProperties("meditrack.tokens")
record TokenValidationProperties(
        @DefaultValue("http://localhost:8180/realms/meditrack/protocol/openid-connect/certs")
        URI jwksUri,
        @DefaultValue("http://localhost:8180/realms/meditrack") String issuer,
        @DefaultValue("meditrack-api") String audience,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout) {
}
