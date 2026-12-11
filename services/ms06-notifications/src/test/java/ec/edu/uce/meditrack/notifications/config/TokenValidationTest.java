package ec.edu.uce.meditrack.notifications.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import ec.edu.uce.meditrack.notifications.TestcontainersConfiguration;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Tokens are checked as MS-01 would issue them. A small HTTP server plays the key endpoint of MS-01,
 * so the real download of the keys is exercised.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class TokenValidationTest {

    // The inbox answers 200 when the token is accepted
    private static final String API_PATH = "/api/v1/notifications";

    private static final RSAKey MS01_KEY = newKey();
    private static final RSAKey OTHER_KEY = newKey();
    private static final AtomicInteger KEY_DOWNLOADS = new AtomicInteger();
    private static final HttpServer MS01 = startKeyServer();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Converter<Jwt, ? extends AbstractAuthenticationToken> jwtAuthenticationConverter;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", () -> "http://localhost:"
                + MS01.getAddress().getPort() + "/.well-known/jwks.json");
    }

    @AfterAll
    static void stopTheKeyServer() {
        MS01.stop(0);
    }

    @Test
    void acceptsAValidToken() throws Exception {
        call(token(MS01_KEY, claims())).andExpect(status().isOk());
    }

    @Test
    void refusesARequestWithoutToken() throws Exception {
        mockMvc.perform(get(API_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate",
                        org.hamcrest.Matchers.startsWith("Bearer")));
    }

    @Test
    void refusesAServiceTokenOnTheEndpointsForPeople() throws Exception {
        JWTClaimsSet service = new JWTClaimsSet.Builder(claims())
                .subject("service:n8n")
                .claim("roles", null)
                .claim("scope", "notifications:create")
                .build();

        call(token(MS01_KEY, service)).andExpect(status().isForbidden());
    }

    @Test
    void acceptsAServiceTokenWithTheScopeOnTheInternalEndpoint() throws Exception {
        createNotice(token(MS01_KEY, serviceClaims("notifications:create")))
                .andExpect(status().isCreated());
    }

    @Test
    void refusesATokenWithoutTheScopeOnTheInternalEndpoint() throws Exception {
        // The token of a person, and a service token with another scope
        createNotice(token(MS01_KEY, claims())).andExpect(status().isForbidden());
        createNotice(token(MS01_KEY, serviceClaims("accounts:read")))
                .andExpect(status().isForbidden());
    }

    @Test
    void refusesAServiceTokenSignedWithAnotherKeyOnTheInternalEndpoint() throws Exception {
        createNotice(token(OTHER_KEY, serviceClaims("notifications:create")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void turnsTheScopeClaimIntoAuthorities() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("service:n8n")
                .claim("scope", "notifications:create")
                .build();

        assertThat(jwtAuthenticationConverter.convert(jwt).getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .contains("SCOPE_notifications:create")
                .noneMatch(authority -> authority.startsWith("ROLE_"));
    }

    @Test
    void refusesAnExpiredToken() throws Exception {
        Instant twentyMinutesAgo = Instant.now().minus(Duration.ofMinutes(20));
        JWTClaimsSet expired = new JWTClaimsSet.Builder(claims())
                .issueTime(Date.from(twentyMinutesAgo))
                .expirationTime(Date.from(twentyMinutesAgo.plus(Duration.ofMinutes(15))))
                .build();

        call(token(MS01_KEY, expired)).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesATokenSignedWithAnotherKey() throws Exception {
        call(token(OTHER_KEY, claims())).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesATokenChangedAfterItWasSigned() throws Exception {
        String[] parts = token(MS01_KEY, claims()).split("\\.");
        String forgedClaims = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                new JWTClaimsSet.Builder(claims()).claim("roles", List.of("ADMIN")).build()
                        .toString().getBytes(StandardCharsets.UTF_8));

        call(parts[0] + "." + forgedClaims + "." + parts[2]).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesATokenForAnotherAudience() throws Exception {
        call(token(MS01_KEY, new JWTClaimsSet.Builder(claims()).audience("another-api").build()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesATokenOfAnotherIssuer() throws Exception {
        call(token(MS01_KEY, new JWTClaimsSet.Builder(claims()).issuer("someone-else").build()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesSomethingThatIsNotAToken() throws Exception {
        call("not-a-token").andExpect(status().isUnauthorized());
    }

    @Test
    void downloadsTheKeysOnceForManyRequests() throws Exception {
        // Other tests also download the keys, for example with a token of an unknown key
        int before = KEY_DOWNLOADS.get();
        for (int i = 0; i < 5; i++) {
            call(token(MS01_KEY, claims())).andExpect(status().isOk());
        }

        assertThat(KEY_DOWNLOADS.get() - before).isLessThanOrEqualTo(1);
    }

    @Test
    void cachedKeysKeepWorkingWhileTheBreakerOfMs01IsOpen() throws Exception {
        // The keys are downloaded and cached, then MS-01 is considered down
        call(token(MS01_KEY, claims())).andExpect(status().isOk());
        CircuitBreaker keys = breakers.circuitBreaker("ms01-keys");
        keys.transitionToOpenState();
        try {
            int before = KEY_DOWNLOADS.get();

            for (int i = 0; i < 3; i++) {
                call(token(MS01_KEY, claims())).andExpect(status().isOk());
            }

            assertThat(KEY_DOWNLOADS.get()).isEqualTo(before);
        } finally {
            keys.reset();
        }
    }

    @Test
    void turnsTheRolesClaimIntoSpringRoles() throws Exception {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("RECEIVING_COORDINATOR", "SUPERVISOR"))
                .build();

        assertThat(jwtAuthenticationConverter.convert(jwt).getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                // Spring Security also records how the caller authenticated (FACTOR_BEARER)
                .filteredOn(authority -> authority.startsWith("ROLE_"))
                .containsExactlyInAnyOrder("ROLE_RECEIVING_COORDINATOR", "ROLE_SUPERVISOR");
    }

    private ResultActions createNotice(String token) throws Exception {
        return mockMvc.perform(post("/internal/v1/notices")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", "test:" + UUID.randomUUID())
                .contentType("application/json")
                .content("{\"recipient_id\":\"" + UUID.randomUUID() + "\",\"type\":\"WELCOME\","
                        + "\"title\":\"Welcome\",\"message\":\"Synthetic\"}"));
    }

    private static JWTClaimsSet serviceClaims(String scope) {
        return new JWTClaimsSet.Builder(claims())
                .subject("service:n8n")
                .claim("roles", null)
                .claim("facility_id", null)
                .claim("scope", scope)
                .build();
    }

    private ResultActions call(String token) throws Exception {
        return mockMvc.perform(get(API_PATH).header("Authorization", "Bearer " + token));
    }

    private static JWTClaimsSet claims() {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer("meditrack-ms01")
                .audience("meditrack-api")
                .subject(UUID.randomUUID().toString())
                .claim("roles", List.of("RECEIVING_COORDINATOR"))
                .claim("facility_id", "hospital-b")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(Duration.ofMinutes(15))))
                .jwtID(UUID.randomUUID().toString())
                .build();
    }

    private static String token(RSAKey key, JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer startKeyServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            byte[] body = new JWKSet(MS01_KEY.toPublicJWK()).toString()
                    .getBytes(StandardCharsets.UTF_8);
            server.createContext("/.well-known/jwks.json", exchange -> {
                KEY_DOWNLOADS.incrementAndGet();
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
