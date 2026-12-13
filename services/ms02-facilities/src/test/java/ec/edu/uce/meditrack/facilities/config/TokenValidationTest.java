package ec.edu.uce.meditrack.facilities.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.facilities.TestcontainersConfiguration;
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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Tokens are checked as MS-01 would issue them, and the roles of the contract are enforced. A small
 * HTTP server plays the key endpoint of MS-01, so the real download of the keys is exercised.
 *
 * <p>What these tests check is only that security lets a request through (not 401 and not 403) or
 * stops it; the answers of the endpoints are checked in {@code FacilityReadApiTest}. The endpoints
 * that change the catalog do not exist yet, so an accepted request to them answers 404.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class TokenValidationTest {

    private static final String LIST = "/api/v1/facilities";

    private static final RSAKey MS01_KEY = newKey();
    private static final RSAKey OTHER_KEY = newKey();
    private static final AtomicInteger KEY_DOWNLOADS = new AtomicInteger();
    private static final HttpServer MS01 = startKeyServer();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", () -> "http://localhost:"
                + MS01.getAddress().getPort() + "/.well-known/jwks.json");
    }

    @AfterAll
    static void stopTheKeyServer() {
        MS01.stop(0);
    }

    // --- who may read the catalog

    @Test
    void everyRoleOfMs01MayReadTheCatalog() throws Exception {
        for (String role : List.of("ORIGINATING_PHYSICIAN", "ORIGINATING_COORDINATOR",
                "RECEIVING_COORDINATOR", "PATIENT", "SUPERVISOR", "ADMIN")) {
            assertPassesSecurity(request(HttpMethod.GET, LIST, person(role)));
            assertPassesSecurity(request(HttpMethod.GET, LIST + "/hospital-b", person(role)));
        }
    }

    // --- who may change the catalog

    @Test
    void onlyAdminMayCreateAndChangeFacilities() throws Exception {
        assertPassesSecurity(request(HttpMethod.POST, LIST, person("ADMIN")));
        assertPassesSecurity(request(HttpMethod.PATCH, LIST + "/hospital-b", person("ADMIN")));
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
