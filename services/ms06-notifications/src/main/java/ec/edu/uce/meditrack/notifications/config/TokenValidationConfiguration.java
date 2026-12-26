package ec.edu.uce.meditrack.notifications.config;

import com.nimbusds.jwt.JWTParser;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.text.ParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.web.client.RestOperations;
import org.springframework.web.client.RestTemplate;

/**
 * Checks every token locally: signature with the published keys of its issuer, issuer, audience
 * and expiry. The issuers are MS-01 and, while the sign-in moves there (US-58), Keycloak when its
 * settings are given. An issuer is contacted only to download its keys, which are cached and
 * downloaded again when a token names an unknown key.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenValidationProperties.class)
class TokenValidationConfiguration {

    @Bean
    JwtDecoder jwtDecoder(TokenValidationProperties properties,
            CircuitBreakerRegistry breakers, CircuitBreakerProperties breakerSettings) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(properties.connectTimeout());
        requests.setReadTimeout(properties.readTimeout());
        RestTemplate keyDownloads = new RestTemplate(requests);
        // A circuit breaker in front of the key downloads; the keys already downloaded keep working
        keyDownloads.getInterceptors().add(new CircuitBreakerInterceptor(
                CircuitBreakerInterceptor.keysBreaker(breakers, breakerSettings)));

        JwtDecoder ms01 = decoder(properties.jwksUri().toString(), properties.issuer(),
                properties.audience(), keyDownloads);
        if (!properties.trustsKeycloak()) {
            return ms01;
        }
        JwtDecoder keycloak = decoder(properties.keycloakJwksUri(), properties.keycloakIssuer(),
                properties.audience(), keyDownloads);
        // The issuer named in the token only chooses the keys; each decoder checks the signature,
        // the issuer, the audience and the expiry again. A token of any other issuer goes to the
        // decoder of MS-01 and is refused there
        return token -> properties.keycloakIssuer().equals(issuerOf(token))
                ? keycloak.decode(token)
                : ms01.decode(token);
    }

    private static JwtDecoder decoder(String jwksUri, String issuer, String audience,
            RestOperations keyDownloads) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withJwkSetUri(jwksUri)
                // Only RS256: a token signed with another algorithm is refused
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(keyDownloads)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                // Expiry and not-before, with one minute of clock tolerance, and the issuer
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        claim -> claim != null && claim.contains(audience))));
        return decoder;
    }

    /** The issuer that a token names, read before its signature is checked; empty if unreadable. */
    private static String issuerOf(String token) {
        try {
            return String.valueOf(JWTParser.parse(token).getJWTClaimsSet().getIssuer());
        } catch (ParseException e) {
            return "";
        }
    }

    /**
     * The {@code roles} claim of a person becomes Spring roles, for example {@code ROLE_ADMIN}, and
     * the {@code scope} claim of a service token becomes authorities, for example {@code
     * SCOPE_notifications:create}. A token of MS-01 carries one of the two, never both.
     */
    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        scopes.setAuthoritiesClaimName("scope");
        scopes.setAuthorityPrefix("SCOPE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Set<GrantedAuthority> authorities = new HashSet<>(roles.convert(jwt));
            authorities.addAll(scopes.convert(jwt));
            return authorities;
        });
        return converter;
    }
}
