package ec.edu.uce.meditrack.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.naming.Context;
import javax.naming.NoPermissionException;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.InitialDirContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
 * The whole registration with nothing simulated except n8n: HTTP request, account created over LDAPS
 * by the delegated service account in Samba, pending account and outbox in PostgreSQL, delivery of the
 * events to a small HTTP server that plays the n8n webhook, verification link and sign-in. It is
 * skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
    "spring.flyway.locations=classpath:db/migration,classpath:db/seed",
    // The test runs the relay itself, so the scheduled rounds must not interfere
    "meditrack.outbox.webhook.poll-interval=1h"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class RegistrationFlowIntegrationTest {

    private static final String PASSWORD = "Synthetic-Pass-2026";
    private static final String WEBHOOK_TOKEN = "test-" + UUID.randomUUID();

    @Container
    private static final GenericContainer<?> SAMBA = TestDirectory.newContainer();

    private static final List<String> RECEIVED = new CopyOnWriteArrayList<>();
    private static final List<String> TOKENS_RECEIVED = new CopyOnWriteArrayList<>();
    private static final AtomicInteger WEBHOOK_STATUS = new AtomicInteger(200);
    private static final HttpServer N8N = startWebhook();

    private static String certificateAuthority;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient database;

    @Autowired
    private RelayOutboxUseCase relay;

    @DynamicPropertySource
    static void useTheTemporaryDirectoryAndWebhook(DynamicPropertyRegistry registry) {
        registry.add("meditrack.directory.url",
                () -> "ldaps://" + SAMBA.getHost() + ":" + SAMBA.getMappedPort(636));
        registry.add("meditrack.directory.ca-certificate",
                RegistrationFlowIntegrationTest::exportTheCertificateAuthority);
        registry.add("meditrack.directory.registrar.password",
                () -> secret("registrar-password"));
        registry.add("meditrack.outbox.webhook.url",
                () -> "http://localhost:" + N8N.getAddress().getPort() + "/webhook/meditrack");
        registry.add("meditrack.outbox.webhook.token", () -> WEBHOOK_TOKEN);
    }

    @BeforeAll
    static void exportTheAuthority() {
        certificateAuthority = exportTheCertificateAuthority();
    }

    @AfterAll
    static void stopTheWebhook() {
        N8N.stop(0);
    }

    @BeforeEach
    void emptyTheWebhookAndTheOutbox() {
        // Events left by other tests would be delivered too and change the counts
        database.sql("UPDATE outbox_events SET status = 'PUBLISHED' WHERE status = 'PENDING'")
                .update();
        RECEIVED.clear();
        TOKENS_RECEIVED.clear();
        WEBHOOK_STATUS.set(200);
    }

    @Test
    void registersVerifiesAndSignsInAPatient() throws Exception {
        String username = newUsername();
        register(username, PASSWORD, username + "@example.com")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"));

        // Pending: the directory accepts the password, MediTrack does not let the account in yet
        signIn(username, PASSWORD).andExpect(status().isUnauthorized());

        assertThat(relay.relayDue()).isEqualTo(1);
        String registered = RECEIVED.getFirst();
        assertThat((String) JsonPath.read(registered, "$.event_type")).isEqualTo("PatientRegistered");
        assertThat((String) JsonPath.read(registered, "$.data.email"))
                .isEqualTo(username + "@example.com");
        assertThat(TOKENS_RECEIVED).containsExactly(WEBHOOK_TOKEN);
        String link = JsonPath.read(registered, "$.data.verification_url");
        String token = link.substring(link.indexOf("token=") + 6);

        mockMvc.perform(get("/api/v1/auth/verify").param("token", token))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("is active")));

        String body = signIn(username, PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JWTClaimsSet claims = SignedJWT.parse(JsonPath.read(body, "$.access_token"))
                .getJWTClaimsSet();
        assertThat(claims.getStringListClaim("roles")).containsExactly("PATIENT");
        assertThat(claims.getStringClaim("patient_id")).startsWith("PAT-REG-");
        assertThat(claims.getClaim("facility_id")).isNull();

        // The activation event reaches n8n, with the subject of the tokens of the patient
        assertThat(relay.relayDue()).isEqualTo(1);
        String activated = RECEIVED.getLast();
        assertThat((String) JsonPath.read(activated, "$.event_type")).isEqualTo("PatientActivated");
        assertThat((String) JsonPath.read(activated, "$.data.account_id"))
                .isEqualTo(claims.getSubject());

        // The link works once, and the delivered event no longer keeps it
        mockMvc.perform(get("/api/v1/auth/verify").param("token", token))
                .andExpect(status().isBadRequest());
        assertThat(database.sql("""
                        SELECT count(*) FROM outbox_events
                        WHERE aggregate_id = ?::uuid AND status = 'PUBLISHED'
                          AND payload ->> 'verification_url' IS NOT NULL
                        """)
                .param(claims.getSubject())
                .query(Long.class).single()).isZero();
    }

    @Test
    void createsTheDirectoryAccountInThePatientsUnitOnly() throws Exception {
        String username = newUsername();
        register(username, PASSWORD, username + "@example.com").andExpect(status().isCreated());

        String found = SAMBA.execInContainer("bash", "-c",
                "source /opt/meditrack/lib.sh && ldaps ldapsearch -LLL -D "
                        + "\"svc-register@meditrack.local\" -w \"$(cat "
                        + TestDirectory.SECRETS + "registrar-password)\" -b "
                        + "DC=meditrack,DC=local \"(sAMAccountName=" + username + ")\" dn")
                .getStdout();
        assertThat(found).contains("CN=" + username + ",OU=Patients,OU=MediTrack");
    }

    @Test
    void doesNotLetTheServiceAccountCreateUsersOutsideThePatientsUnit() {
        assertThatThrownBy(() -> {
            InitialDirContext registrar = new InitialDirContext(registrarEnvironment());
            try {
                BasicAttributes user = new BasicAttributes(true);
                BasicAttribute objectClass = new BasicAttribute("objectClass", "user");
                user.put(objectClass);
                user.put("sAMAccountName", "intruder1");
                registrar.createSubcontext(
                        "CN=intruder1,OU=OriginatingPhysicians,OU=MediTrack,DC=meditrack,DC=local", user);
            } finally {
                registrar.close();
            }
        }).isInstanceOf(NoPermissionException.class);
    }

    @Test
    void refusesANameThatIsTaken() throws Exception {
        String username = newUsername();
        register(username, PASSWORD, username + "@example.com").andExpect(status().isCreated());

        register(username, PASSWORD, "other@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Username not available"));
        // Staff accounts and directory accounts outside MediTrack, such as the service account
        register("physician01", PASSWORD, "x@example.com").andExpect(status().isConflict());
        register("svc-register", PASSWORD, "x@example.com").andExpect(status().isConflict());
    }

    @Test
    void refusesAWeakPasswordAndLeavesNothingBehind() throws Exception {
        String username = newUsername();

        // Long enough for MediTrack, but without the character classes that the policy requires
        register(username, "onlylowercaseletters", username + "@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("The password does not meet the password policy"));

        // The same name can be registered at once with a valid password
        register(username, PASSWORD, username + "@example.com").andExpect(status().isCreated());
        assertThat(relay.relayDue()).isEqualTo(1);
    }

    @Test
    void refusesInvalidFieldsAndHasNoRoleField() throws Exception {
        register("x", PASSWORD, "x@example.com").andExpect(status().isBadRequest());
        register(newUsername(), PASSWORD, "not-an-email").andExpect(status().isBadRequest());

        // A role in the body is ignored: the account is always a patient
        String username = newUsername();
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD
                                + "\",\"email\":\"a@example.com\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isCreated());
        assertThat(database.sql("""
                        SELECT string_agg(r.role, ',') FROM role_assignments r
                        JOIN app_accounts a ON a.id = r.account_id WHERE a.username = ?
                        """)
                .param(username).query(String.class).single()).isEqualTo("PATIENT");
    }

    @Test
    void keepsTheEventWhileTheWebhookFailsAndDeliversItLater() throws Exception {
        String username = newUsername();
        register(username, PASSWORD, username + "@example.com").andExpect(status().isCreated());

        WEBHOOK_STATUS.set(503);
        assertThat(relay.relayDue()).isZero();
        Map<String, Object> waiting = database.sql("""
                        SELECT o.status, o.attempts, o.last_error FROM outbox_events o
                        JOIN app_accounts a ON a.id = o.aggregate_id WHERE a.username = ?
                        """)
                .param(username).query().singleRow();
        assertThat(waiting).containsEntry("status", "PENDING").containsEntry("attempts", 1)
                .containsEntry("last_error", "HTTP 503");

        // The next attempt is due after the backoff; bring it forward instead of waiting. An hour
        // earlier, because the clock of the database container can differ from the computer's
        database.sql("""
                        UPDATE outbox_events SET next_attempt_at = now() - interval '1 hour'
                        WHERE status = 'PENDING'
                        """)
                .update();
        WEBHOOK_STATUS.set(200);
        assertThat(relay.relayDue()).isEqualTo(1);
    }

    @Test
    void refusesAnUnknownVerificationLink() throws Exception {
        mockMvc.perform(get("/api/v1/auth/verify").param("token", "A".repeat(43)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("not valid")));
        mockMvc.perform(get("/api/v1/auth/verify")).andExpect(status().isBadRequest());
    }

    private ResultActions register(String username, String password, String email)
            throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password
                        + "\",\"email\":\"" + email + "\"}"));
    }

    private ResultActions signIn(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }

    private static String newUsername() {
        return "pt" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private static Hashtable<String, String> registrarEnvironment() {
        Hashtable<String, String> environment = new Hashtable<>();
        environment.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        environment.put(Context.PROVIDER_URL,
                "ldaps://" + SAMBA.getHost() + ":" + SAMBA.getMappedPort(636));
        environment.put(Context.SECURITY_AUTHENTICATION, "simple");
        environment.put(Context.SECURITY_PRINCIPAL, "svc-register@meditrack.local");
        environment.put(Context.SECURITY_CREDENTIALS, secret("registrar-password"));
        // The same trust store as the application: only the authority of the test directory
        environment.put("java.naming.ldap.factory.socket",
                "ec.edu.uce.meditrack.identity.adapters.ldap.DirectorySocketFactory");
        return environment;
    }

    private static String secret(String name) {
        try {
            return TestDirectory.read(SAMBA, TestDirectory.SECRETS + name).strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String exportTheCertificateAuthority() {
        if (certificateAuthority != null) {
            return certificateAuthority;
        }
        try {
            Path file = Files.createTempFile("directory-ca", ".pem");
            file.toFile().deleteOnExit();
            Files.writeString(file, TestDirectory.read(SAMBA, TestDirectory.CA_CERTIFICATE));
            certificateAuthority = file.toString();
            return certificateAuthority;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static HttpServer startWebhook() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/webhook/meditrack", exchange -> {
                byte[] body = exchange.getRequestBody().readAllBytes();
                int answer = WEBHOOK_STATUS.get();
                if (answer == 200) {
                    RECEIVED.add(new String(body, StandardCharsets.UTF_8));
                    TOKENS_RECEIVED.add(
                            exchange.getRequestHeaders().getFirst("X-MediTrack-Webhook-Token"));
                }
                exchange.sendResponseHeaders(answer, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
