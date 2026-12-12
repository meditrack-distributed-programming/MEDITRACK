package ec.edu.uce.meditrack.referrals.adapters.security;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How MS-03 checks the access tokens of MS-01.
 *
 * @param jwksUri address of the public keys of MS-01
 * @param issuer expected {@code iss} claim
 * @param audience value that the {@code aud} claim must contain
 * @param connectTimeout time limit to connect to MS-01 when the keys are downloaded
 * @param readTimeout time limit to receive the keys
 */
@ConfigurationProperties("meditrack.tokens")
record TokenValidationProperties(
        @DefaultValue("http://localhost:8081/.well-known/jwks.json") URI jwksUri,
        @DefaultValue("meditrack-ms01") String issuer,
        @DefaultValue("meditrack-api") String audience,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout) {}
