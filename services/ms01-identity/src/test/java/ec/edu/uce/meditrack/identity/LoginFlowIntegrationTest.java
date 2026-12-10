package ec.edu.uce.meditrack.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The whole sign-in with nothing simulated: HTTP request, LDAPS bind against Samba, assignments in
 * PostgreSQL and signed token. It is skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class LoginFlowIntegrationTest {

    @Container
    private static final GenericContainer<?> SAMBA = TestDirectory.newContainer();

    private static Map<String, String> passwords;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient database;

    @DynamicPropertySource
    static void useTheTemporaryDirectory(DynamicPropertyRegistry registry) {
        registry.add("meditrack.directory.url",
                () -> "ldaps://" + SAMBA.getHost() + ":" + SAMBA.getMappedPort(636));
        registry.add("meditrack.directory.ca-certificate",
                LoginFlowIntegrationTest::exportTheCertificateAuthority);
    }

    @BeforeAll
    static void readTheGeneratedPasswords() throws Exception {
        passwords = TestDirectory.passwords(SAMBA);
    }

    @Test
    void signsInACoordinatorOfTheReceivingHospitalTwice() throws Exception {
        JWTClaimsSet first = claims("recvcoord01");
        JWTClaimsSet second = claims("recvcoord01");

        assertThat(first.getStringListClaim("roles")).containsExactly("RECEIVING_COORDINATOR");
        assertThat(first.getStringClaim("facility_id")).isEqualTo("hospital-b");
        assertThat(second.getSubject()).isEqualTo(first.getSubject());
        // The first sign-in linked the account with the identifier of the directory
        assertThat(database.sql("""
                        SELECT id FROM app_accounts
                        WHERE username = 'recvcoord01' AND ad_object_guid IS NOT NULL
                        """)
                .query(UUID.class)
                .single())
                .hasToString(first.getSubject());
    }

    @Test
    void givesAPatientTheLinkedPatient() throws Exception {
        JWTClaimsSet patient = claims("patient01");

        assertThat(patient.getStringClaim("patient_id")).isEqualTo("PAT-SYN-0001");
        assertThat(patient.getClaim("facility_id")).isNull();
    }

    @Test
    void refusesAWrongPassword() throws Exception {
        signIn("physician01", "not the password").andExpect(status().isUnauthorized());
    }

    @Test
    void refusesAnAccountDisabledInTheDirectory() throws Exception {
        signIn("physician04", passwords.get("physician04")).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesADirectoryUserWithoutRolesInMediTrack() throws Exception {
        signIn("mtadmin04", passwords.get("mtadmin04")).andExpect(status().isUnauthorized());
    }

    private JWTClaimsSet claims(String username) throws Exception {
        String body = signIn(username, passwords.get(username))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return SignedJWT.parse(JsonPath.read(body, "$.access_token")).getJWTClaimsSet();
    }

    private ResultActions signIn(String username, String password) throws Exception {
        String body = "{\"username\":\"" + username + "\",\"password\":\""
                + password.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String exportTheCertificateAuthority() {
        try {
            Path file = Files.createTempFile("directory-ca", ".pem");
            file.toFile().deleteOnExit();
            Files.writeString(file, TestDirectory.read(SAMBA, TestDirectory.CA_CERTIFICATE));
            return file.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
