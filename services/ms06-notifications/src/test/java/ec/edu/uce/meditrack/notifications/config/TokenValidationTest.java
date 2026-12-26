package ec.edu.uce.meditrack.notifications.config;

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
    // Plays the realm of Keycloak, served by the same small HTTP server
    private static final RSAKey KEYCLOAK_KEY = newKey();
    private static final String KEYCLOAK_ISSUER = "http://localhost:8180/realms/meditrack";
    private static final String KEYCLOAK_CERTS = "/realms/meditrack/protocol/openid-connect/certs";
    private static final AtomicInteger KEY_DOWNLOADS = new AtomicInteger();
    private static final HttpServer MS01 = startKeyServer();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", () -> "http://localhost:"
                + MS01.getAddress().getPort() + "/.well-known/jwks.json");
        registry.add("meditrack.tokens.keycloak-jwks-uri", () -> "http://localhost:"
                + MS01.getAddress().getPort() + KEYCLOAK_CERTS);
        registry.add("meditrack.tokens.keycloak-issuer", () -> KEYCLOAK_ISSUER);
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

    // --- tokens of Keycloak, trusted next to MS-01 while the sign-in moves there (US-58)

    @Test
    void acceptsTheTokensOfKeycloakAndRefusesAnUnknownIssuer() throws Exception {
        call(token(KEYCLOAK_KEY, issuedBy(KEYCLOAK_ISSUER))).andExpect(status().isOk());
        // Naming Keycloak is not enough: the token must be signed with the key of Keycloak
        call(token(MS01_KEY, issuedBy(KEYCLOAK_ISSUER)))
                .andExpect(status().isUnauthorized());
        // Any other issuer is refused, even when the key is one that MS-01 publishes
        call(token(MS01_KEY, issuedBy("http://localhost:9999/realms/other")))
                .andExpect(status().isUnauthorized());
    }

    private static JWTClaimsSet issuedBy(String issuer) {
        return new JWTClaimsSet.Builder(claims()).issuer(issuer).build();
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
            byte[] keycloakBody = new JWKSet(KEYCLOAK_KEY.toPublicJWK()).toString()
                    .getBytes(StandardCharsets.UTF_8);
            server.createContext(KEYCLOAK_CERTS, exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, keycloakBody.length);
                exchange.getResponseBody().write(keycloakBody);
                exchange.close();
            });
            server.start();
            return server;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
