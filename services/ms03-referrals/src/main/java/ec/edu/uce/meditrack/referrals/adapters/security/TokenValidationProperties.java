package ec.edu.uce.meditrack.referrals.adapters.security;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How MS-03 checks the access tokens of MS-01 and, while the sign-in moves there, of Keycloak.
 *
 * @param jwksUri address of the public keys of MS-01
 * @param issuer expected {@code iss} claim of MS-01
 * @param audience value that the {@code aud} claim must contain
 * @param connectTimeout time limit to connect when the keys are downloaded
 * @param readTimeout time limit to receive the keys
 * @param keycloakJwksUri address of the public keys of the realm of Keycloak; empty when Keycloak
 *     is not trusted
 * @param keycloakIssuer {@code iss} claim of the tokens of Keycloak (the address of the realm)
 */
@ConfigurationProperties("meditrack.tokens")
record TokenValidationProperties(
        @DefaultValue("http://localhost:8081/.well-known/jwks.json") URI jwksUri,
        @DefaultValue("meditrack-ms01") String issuer,
        @DefaultValue("meditrack-api") String audience,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout,
        @DefaultValue("") String keycloakJwksUri,
        @DefaultValue("") String keycloakIssuer) {

    /** Keycloak is trusted only when both of its settings are given. */
    boolean trustsKeycloak() {
        return !keycloakJwksUri.isBlank() && !keycloakIssuer.isBlank();
    }
}
