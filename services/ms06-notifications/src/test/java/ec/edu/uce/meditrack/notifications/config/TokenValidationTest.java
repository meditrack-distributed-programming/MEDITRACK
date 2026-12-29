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
 * Tokens are checked as the realm {@code meditrack} of Keycloak issues them. A small HTTP server
 * plays the key endpoint of the realm, so the real download of the keys is exercised.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class TokenValidationTest {

    // The inbox answers 200 when the token is accepted
    private static final String API_PATH = "/api/v1/notifications";

    private static final RSAKey KEYCLOAK_KEY = newKey();
    private static final RSAKey OTHER_KEY = newKey();
    private static final String ISSUER = "http://localhost:8180/realms/meditrack";
    private static final String CERTS = "/realms/meditrack/protocol/openid-connect/certs";
    private static final HttpServer KEYCLOAK = startKeyServer();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri",
                () -> "http://localhost:" + KEYCLOAK.getAddress().getPort() + CERTS);
        registry.add("meditrack.tokens.issuer", () -> ISSUER);
    }

    @AfterAll
    static void stopTheKeyServer() {
        KEYCLOAK.stop(0);
    }

    @Test
    void acceptsAValidToken() throws Exception {
        call(token(KEYCLOAK_KEY, claims())).andExpect(status().isOk());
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
        createNotice(token(KEYCLOAK_KEY, serviceClaims("notifications:create")))
                .andExpect(status().isCreated());
    }

    @Test
    void refusesATokenWithoutTheScopeOnTheInternalEndpoint() throws Exception {
        // The token of a person, and a service token with another scope
        createNotice(token(KEYCLOAK_KEY, claims())).andExpect(status().isForbidden());
        createNotice(token(KEYCLOAK_KEY, serviceClaims("accounts:read")))
                .andExpect(status().isForbidden());
    }

    @Test
    void refusesAnExpiredToken() throws Exception {
        Instant twentyMinutesAgo = Instant.now().minus(Duration.ofMinutes(20));
        JWTClaimsSet expired = new JWTClaimsSet.Builder(claims())
                .issueTime(Date.from(twentyMinutesAgo))
                .expirationTime(Date.from(twentyMinutesAgo.plus(Duration.ofMinutes(15))))
                .build();

        call(token(KEYCLOAK_KEY, expired)).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesATokenSignedWithAnotherKey() throws Exception {
        // Naming the realm is not enough: the token must be signed with a key of the realm
        call(token(OTHER_KEY, claims())).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesTheOldTokensOfMs01() throws Exception {
        // Keycloak is the only issuer (US-57): the issuer of MS-01 is refused, even with a good key
        call(token(KEYCLOAK_KEY, issuedBy("meditrack-ms01"))).andExpect(status().isUnauthorized());
        call(token(KEYCLOAK_KEY, issuedBy("http://localhost:9999/realms/other")))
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
                .issuer(ISSUER)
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
            byte[] body = new JWKSet(KEYCLOAK_KEY.toPublicJWK()).toString()
                    .getBytes(StandardCharsets.UTF_8);
            server.createContext(CERTS, exchange -> {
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
