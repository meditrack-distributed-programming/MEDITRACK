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
 * Tokens are checked as the realm of Keycloak issues them, and the roles of the contract are
 * enforced. A small HTTP server plays the key endpoint of the realm, so the real download of the
 * keys is exercised.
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

    private static final RSAKey KEYCLOAK_KEY = newKey();
    private static final RSAKey OTHER_KEY = newKey();
    private static final String ISSUER = "http://localhost:8180/realms/meditrack";
    private static final String CERTS = "/realms/meditrack/protocol/openid-connect/certs";
    private static final HttpServer KEYCLOAK = startKeyServer();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", () -> "http://localhost:"
                + KEYCLOAK.getAddress().getPort() + CERTS);
        registry.add("meditrack.tokens.issuer", () -> ISSUER);
    }

    @AfterAll
    static void stopTheKeyServer() {
        KEYCLOAK.stop(0);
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

        listWith(token(KEYCLOAK_KEY, expired)).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesATokenSignedWithAnotherKey() throws Exception {
        listWith(token(OTHER_KEY, claims(List.of("ADMIN")))).andExpect(status().isUnauthorized());
    }

    // --- Keycloak is the only issuer (US-57)

    @Test
    void refusesTheOldTokensOfMs01() throws Exception {
        // Even signed with the key of the realm, a token that names another issuer is refused
        listWith(token(KEYCLOAK_KEY, issuedBy("meditrack-ms01")))
                .andExpect(status().isUnauthorized());
        listWith(token(KEYCLOAK_KEY, issuedBy("http://localhost:9999/realms/other")))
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
        return token(KEYCLOAK_KEY, claims(List.of(role)));
    }

    private static JWTClaimsSet claims(List<String> roles) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience("meditrack-api")
                .subject(UUID.randomUUID().toString())
                .claim("roles", roles)
                .claim("facility_id", "hospital-b")
                // Keycloak writes it in the token of a patient account; it is the scope of what a patient reads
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
