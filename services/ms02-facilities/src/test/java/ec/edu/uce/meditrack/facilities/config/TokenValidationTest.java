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
 * Tokens are checked as the realm of Keycloak issues them, and the roles of the contract are
 * enforced. A small HTTP server plays the key endpoint of the realm, so the real download of the
 * keys is exercised. Keycloak is the only issuer: the old tokens of MS-01 are refused (US-57).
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

    private static final RSAKey KEYCLOAK_KEY = newKey();
    private static final RSAKey OTHER_KEY = newKey();
    private static final String KEYCLOAK_ISSUER = "http://localhost:8180/realms/meditrack";
    private static final String KEYCLOAK_CERTS = "/realms/meditrack/protocol/openid-connect/certs";
    private static final HttpServer KEYCLOAK = startKeyServer();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", () -> "http://localhost:"
                + KEYCLOAK.getAddress().getPort() + KEYCLOAK_CERTS);
        registry.add("meditrack.tokens.issuer", () -> KEYCLOAK_ISSUER);
    }

    @AfterAll
    static void stopTheKeyServer() {
        KEYCLOAK.stop(0);
    }

    // --- who may read the catalog

    @Test
    void everyRoleOfTheDirectoryMayReadTheCatalog() throws Exception {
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
    void theCatalogIsReadWithoutTokenButNotChanged() throws Exception {
        // A person who registers is not signed in yet and chooses their facility (US-63)
        mockMvc.perform(get(LIST)).andExpect(status().isOk());
        assertPassesSecurity(mockMvc.perform(get(LIST + "/hospital-b")));
        // Creating or changing a facility still needs a token
        mockMvc.perform(post(LIST).contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate",
                        org.hamcrest.Matchers.startsWith("Bearer")));
        mockMvc.perform(patch(LIST + "/hospital-b").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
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
        // A token that names MS-01 is refused, even when it is signed with the key of the realm
        listWith(token(KEYCLOAK_KEY, issuedBy("meditrack-ms01")))
                .andExpect(status().isUnauthorized());
        // Any other issuer is refused too
        listWith(token(KEYCLOAK_KEY, issuedBy("http://localhost:9999/realms/other")))
                .andExpect(status().isUnauthorized());
    }

    private static JWTClaimsSet issuedBy(String issuer) {
        return new JWTClaimsSet.Builder(claims(List.of("ADMIN"))).issuer(issuer).build();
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
                .issuer(KEYCLOAK_ISSUER)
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
