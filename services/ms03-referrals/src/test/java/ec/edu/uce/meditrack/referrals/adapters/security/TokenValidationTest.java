package ec.edu.uce.meditrack.referrals.adapters.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Tokens are checked as MS-01 would issue them, and the roles of the contract are enforced. A small
 * HTTP server plays the key endpoint of MS-01, so the real download of the keys is exercised.
 *
 * <p>What these tests check is only that security lets a request through (not 401 and not 403) or
 * stops it. The endpoints are written by later tasks, so a request that security accepts answers 404
 * for now.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class TokenValidationTest {

    private static final String LIST = "/api/v1/referrals";
    private static final String REFERRAL = "3f6b1c1e-5b0e-4a8e-9d6e-0f6b2a7d9c11";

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

    // --- who may use the referrals

    @Test
    void thePeopleWhoTakePartInAReferralPassSecurity() throws Exception {
        for (String role : List.of("ORIGINATING_PHYSICIAN", "ORIGINATING_COORDINATOR",
                "RECEIVING_COORDINATOR", "PATIENT")) {
            assertPassesSecurity(request(HttpMethod.GET, LIST, person(role)));
            assertPassesSecurity(request(HttpMethod.GET, LIST + "/search", person(role)));
            assertPassesSecurity(request(HttpMethod.GET, LIST + "/" + REFERRAL, person(role)));
            assertPassesSecurity(request(HttpMethod.POST, LIST, person(role)));
            // A patient passes security here, but the domain refuses every change a patient tries
            // (also 403), so the actions are checked with the staff roles only.
            if (role.equals("PATIENT")) {
                continue;
            }
            for (String action : List.of("receive", "accept", "return", "resubmit", "close")) {
                assertPassesSecurity(
                        request(HttpMethod.POST, LIST + "/" + REFERRAL + "/" + action, person(role)));
            }
        }
    }

    @Test
    void supervisorAndAdminHaveNoAccessToReferrals() throws Exception {
        for (String role : List.of("SUPERVISOR", "ADMIN")) {
            request(HttpMethod.GET, LIST, person(role)).andExpect(status().isForbidden());
            request(HttpMethod.GET, LIST + "/" + REFERRAL, person(role))
                    .andExpect(status().isForbidden());
            request(HttpMethod.POST, LIST, person(role)).andExpect(status().isForbidden());
        }
    }

    // --- what makes a token valid

    @Test
    void refusesARequestWithoutToken() throws Exception {
        mockMvc.perform(get(LIST))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate",
                        org.hamcrest.Matchers.startsWith("Bearer")));
    }

    @Test
    void refusesAnExpiredToken() throws Exception {
        Instant twentyMinutesAgo = Instant.now().minus(Duration.ofMinutes(20));
        JWTClaimsSet expired = new JWTClaimsSet.Builder(claims(List.of("ADMIN")))
                .issueTime(Date.from(twentyMinutesAgo))
                .expirationTime(Date.from(twentyMinutesAgo.plus(Duration.ofMinutes(15))))
                .build();

        listWith(token(MS01_KEY, expired)).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesATokenSignedWithAnotherKey() throws Exception {
        listWith(token(OTHER_KEY, claims(List.of("ADMIN")))).andExpect(status().isUnauthorized());
    }

    // --- how the claims become authorities

    // --- tokens of Keycloak, trusted next to MS-01 while the sign-in moves there (US-58)

    @Test
    void acceptsTheTokensOfKeycloakAndRefusesAnUnknownIssuer() throws Exception {
        assertPassesSecurity(listWith(token(KEYCLOAK_KEY, issuedBy(KEYCLOAK_ISSUER))));
        // Naming Keycloak is not enough: the token must be signed with the key of Keycloak
        listWith(token(MS01_KEY, issuedBy(KEYCLOAK_ISSUER)))
                .andExpect(status().isUnauthorized());
        // Any other issuer is refused, even when the key is one that MS-01 publishes
        listWith(token(MS01_KEY, issuedBy("http://localhost:9999/realms/other")))
                .andExpect(status().isUnauthorized());
    }

    private static JWTClaimsSet issuedBy(String issuer) {
        return new JWTClaimsSet.Builder(claims(List.of("ORIGINATING_PHYSICIAN"))).issuer(issuer).build();
    }

    // --- helpers

    private void assertPassesSecurity(ResultActions result) throws Exception {
        MvcResult done = result.andReturn();
        assertThat(done.getResponse().getStatus()).isNotIn(401, 403);
    }

    private ResultActions request(HttpMethod method, String path, String token) throws Exception {
        MockHttpServletRequestBuilder builder = switch (method.name()) {
            case "POST" -> post(path).contentType("application/json").content("{}");
            case "PATCH" -> patch(path).contentType("application/json").content("{}");
            case "DELETE" -> org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .delete(path);
            default -> get(path);
        };
        return mockMvc.perform(builder.header("Authorization", "Bearer " + token));
    }

    private ResultActions listWith(String token) throws Exception {
        return request(HttpMethod.GET, LIST, token);
    }

    private static String person(String role) throws Exception {
        return token(MS01_KEY, claims(List.of(role)));
    }

    private static JWTClaimsSet claims(List<String> roles) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer("meditrack-ms01")
                .audience("meditrack-api")
                .subject(UUID.randomUUID().toString())
                .claim("roles", roles)
                .claim("facility_id", "hospital-b")
                // MS-01 writes it in the token of a patient account; it is the scope of what a patient reads
                .claim("patient_id", "PAT-SYN-0001")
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
