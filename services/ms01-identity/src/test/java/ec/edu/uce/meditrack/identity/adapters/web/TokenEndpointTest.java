package ec.edu.uce.meditrack.identity.adapters.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import ec.edu.uce.meditrack.identity.TestcontainersConfiguration;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** The service token endpoint, with the real database and the real hashing. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@ExtendWith(OutputCaptureExtension.class)
@Tag("functional")
class TokenEndpointTest {

    private static final String PATH = "/api/v1/auth/token";
    // Generated for each run, so no secret is written in the repository
    private static final String SECRET = UUID.randomUUID().toString();
    private static final String GRANT = "grant_type=client_credentials";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JWKSet publishedKeys;

    @Autowired
    private JdbcClient database;

    @MockitoBean
    private DirectoryPort directory;

    @DynamicPropertySource
    static void configureTheAutomationClient(DynamicPropertyRegistry registry) {
        registry.add("meditrack.n8n-client.secret", () -> SECRET);
    }

    @Test
    void issuesAScopedTokenOfFiveMinutesWithBasicAuthentication() throws Exception {
        String body = mockMvc.perform(form(GRANT).header("Authorization", basic("n8n", SECRET)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").value(300))
                .andExpect(jsonPath("$.scope").value("notifications:create"))
                .andReturn().getResponse().getContentAsString();

        SignedJWT token = SignedJWT.parse(JsonPath.read(body, "$.access_token"));
        assertThat(token.verify(new RSASSAVerifier(
                publishedKeys.getKeys().getFirst().toRSAKey()))).isTrue();
        JWTClaimsSet claims = token.getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo("service:n8n");
        assertThat(claims.getIssuer()).isEqualTo("meditrack-ms01");
        assertThat(claims.getAudience()).containsExactly("meditrack-api");
        assertThat(claims.getStringClaim("scope")).isEqualTo("notifications:create");
        assertThat(claims.getClaims()).doesNotContainKeys("roles", "patient_id", "facility_id");
        assertThat(Duration.between(claims.getIssueTime().toInstant(),
                claims.getExpirationTime().toInstant())).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void acceptsTheCredentialsAsFieldsOfTheForm() throws Exception {
        mockMvc.perform(form(GRANT + "&client_id=n8n&client_secret=" + SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty());
    }

    @Test
    void refusesAWrongSecretAndAnUnknownClientInTheSameWay() throws Exception {
        String wrongSecret = refused(basic("n8n", "x".repeat(36)));
        String unknownClient = refused(basic("nobody", SECRET));

        assertThat(wrongSecret).isEqualTo(unknownClient);
    }

    @Test
    void refusesARequestWithoutCredentials() throws Exception {
        mockMvc.perform(form(GRANT))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid_client"));
        mockMvc.perform(form(GRANT).header("Authorization", "Basic not-base64!"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ignoresCredentialsWrittenInTheAddress() throws Exception {
        mockMvc.perform(post(PATH + "?client_id=n8n&client_secret=" + SECRET)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content(GRANT))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesTwoWaysOfAuthentication() throws Exception {
        mockMvc.perform(form(GRANT + "&client_id=n8n")
                        .header("Authorization", basic("n8n", SECRET)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"));
    }

    @Test
    void acceptsOnlyTheClientCredentialsGrant() throws Exception {
        mockMvc.perform(form("grant_type=password").header("Authorization", basic("n8n", SECRET)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("unsupported_grant_type"));
        mockMvc.perform(form("scope=x").header("Authorization", basic("n8n", SECRET)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_request"));
    }

    @Test
    void refusesAScopeThatTheClientDoesNotHave() throws Exception {
        mockMvc.perform(form(GRANT + "&scope=accounts:delete")
                        .header("Authorization", basic("n8n", SECRET)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_scope"));
    }

    @Test
    void refusesADisabledClient() throws Exception {
        database.sql("UPDATE service_clients SET status = 'DISABLED' WHERE client_id = 'n8n'")
                .update();

        mockMvc.perform(form(GRANT).header("Authorization", basic("n8n", SECRET)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void storesOnlyAHashOfTheSecret() {
        String stored = database
                .sql("SELECT secret_hash FROM service_clients WHERE client_id = 'n8n'")
                .query(String.class)
                .single();

        assertThat(stored).startsWith("$2").doesNotContain(SECRET);
    }

    @Test
    void neverLogsTheSecretOrTheToken(CapturedOutput output) throws Exception {
        String body = mockMvc.perform(form(GRANT).header("Authorization", basic("n8n", SECRET)))
                .andReturn().getResponse().getContentAsString();

        assertThat(output.getAll())
                .contains("service_token_request")
                .doesNotContain(SECRET)
                .doesNotContain((String) JsonPath.read(body, "$.access_token"));
    }

    private String refused(String authorization) throws Exception {
        return mockMvc.perform(form(GRANT).header("Authorization", authorization))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Basic realm=\"meditrack-ms01\""))
                .andExpect(jsonPath("$.error").value("invalid_client"))
                .andReturn().getResponse().getContentAsString();
    }

    private static MockHttpServletRequestBuilder form(String body) {
        return post(PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED).content(body);
    }

    private static String basic(String clientId, String secret) {
        return "Basic " + Base64.getEncoder()
                .encodeToString((clientId + ":" + secret).getBytes(StandardCharsets.UTF_8));
    }
}
