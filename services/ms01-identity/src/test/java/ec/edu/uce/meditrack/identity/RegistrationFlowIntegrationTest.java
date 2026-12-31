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
import com.sun.net.httpserver.HttpServer;
import ec.edu.uce.meditrack.identity.ports.in.RelayOutboxUseCase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
import javax.naming.NamingException;
import javax.naming.NoPermissionException;
import javax.naming.directory.Attributes;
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
 * The whole registration with nothing simulated except n8n and MS-11: HTTP request, account created
 * over LDAPS by the delegated service account in Samba, profile sent to a small HTTP server that
 * plays the internal API of MS-11, pending account and outbox in PostgreSQL, delivery of the events
 * to another one that plays the n8n webhook, and verification link. The sign-in itself belongs to
 * Keycloak. It is skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
    // The test runs the relay itself, so the scheduled rounds must not interfere
    "meditrack.outbox.webhook.poll-interval=1h"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class RegistrationFlowIntegrationTest {

    private static final String PASSWORD = "Synthetic-Pass-2026";
    private static final String PATIENTS_OU = "OU=Patients,OU=MediTrack,DC=meditrack,DC=local";
    private static final String PATIENT_GROUP =
            "CN=PATIENT,OU=Groups,OU=MediTrack,DC=meditrack,DC=local";
    // userAccountControl of a normal account, and of the same account disabled
    private static final String NORMAL_ACCOUNT = "512";
    private static final String DISABLED_ACCOUNT = "514";
    private static final String WEBHOOK_TOKEN = "test-" + UUID.randomUUID();
    private static final String MS11_TOKEN = "test-" + UUID.randomUUID();

    @Container
    private static final GenericContainer<?> SAMBA = TestDirectory.newContainer();

    private static final List<String> RECEIVED = new CopyOnWriteArrayList<>();
    private static final List<String> TOKENS_RECEIVED = new CopyOnWriteArrayList<>();
    private static final AtomicInteger WEBHOOK_STATUS = new AtomicInteger(200);
    private static final HttpServer N8N = startWebhook();
    // What the internal API of MS-11 received ("PUT /internal/v1/patients/PAT-REG-..."), and its answer
    private static final List<String> PROFILE_CALLS = new CopyOnWriteArrayList<>();
    private static final List<String> MS11_TOKENS_RECEIVED = new CopyOnWriteArrayList<>();
    private static final AtomicInteger MS11_STATUS = new AtomicInteger(201);
    private static final HttpServer MS11 = startPatientRegistry();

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
        registry.add("meditrack.patient-registry.url",
                () -> "http://localhost:" + MS11.getAddress().getPort());
        registry.add("meditrack.patient-registry.token", () -> MS11_TOKEN);
    }

    @BeforeAll
    static void exportTheAuthority() {
        certificateAuthority = exportTheCertificateAuthority();
    }

    @AfterAll
    static void stopTheWebhookAndTheRegistry() {
        N8N.stop(0);
        MS11.stop(0);
    }

    @BeforeEach
    void emptyTheWebhookAndTheOutbox() {
        // Events left by other tests would be delivered too and change the counts
        database.sql("UPDATE outbox_events SET status = 'PUBLISHED' WHERE status = 'PENDING'")
                .update();
        RECEIVED.clear();
        TOKENS_RECEIVED.clear();
        WEBHOOK_STATUS.set(200);
        PROFILE_CALLS.clear();
        MS11_TOKENS_RECEIVED.clear();
        MS11_STATUS.set(201);
    }

    @Test
    void registersAndVerifiesAPatient() throws Exception {
        String username = newUsername();
        register(username, PASSWORD, username + "@example.com")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"));

        // Pending: the directory keeps the account disabled, so Keycloak cannot sign it in yet.
        // The directory holds the whole patient (US-55): email, patient id and the patient group
        Attributes pending = directoryAccount(username);
        assertThat(pending.get("userAccountControl").get()).isEqualTo(DISABLED_ACCOUNT);
        assertThat(pending.get("mail").get()).isEqualTo(username + "@example.com");
        assertThat((String) pending.get("employeeNumber").get()).startsWith("PAT-REG-");
        assertThat(pending.get("memberOf").get()).isEqualTo(PATIENT_GROUP);
        // Step 2 of the Saga: the profile was created in MS-11 with the same patient id and the
        // service token of MS-01
        assertThat(PROFILE_CALLS).containsExactly(
                "PUT /internal/v1/patients/" + pending.get("employeeNumber").get());
        assertThat(MS11_TOKENS_RECEIVED).containsExactly("Bearer " + MS11_TOKEN);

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

        // The verification enabled the directory account, which keeps the same patient id, so
        // Keycloak can now sign the patient in
        Attributes active = directoryAccount(username);
        assertThat(active.get("userAccountControl").get()).isEqualTo(NORMAL_ACCOUNT);
        assertThat(active.get("employeeNumber").get()).isEqualTo(pending.get("employeeNumber").get());

        // The activation event reaches n8n with the objectGUID of the directory account, which
        // Keycloak puts in the sub of the tokens, so the welcome notice reaches the inbox
        String accountId = objectGuid(username).toString();
        assertThat(relay.relayDue()).isEqualTo(1);
        String activated = RECEIVED.getLast();
        assertThat((String) JsonPath.read(activated, "$.event_type")).isEqualTo("PatientActivated");
        assertThat((String) JsonPath.read(activated, "$.data.account_id")).isEqualTo(accountId);

        // The link works once, and the delivered event no longer keeps it
        mockMvc.perform(get("/api/v1/auth/verify").param("token", token))
                .andExpect(status().isBadRequest());
        assertThat(database.sql("""
                        SELECT count(*) FROM outbox_events
                        WHERE aggregate_id = ?::uuid AND status = 'PUBLISHED'
                          AND payload ->> 'verification_url' IS NOT NULL
                        """)
                .param(accountId)
                .query(Long.class).single()).isZero();
    }

    @Test
    void removesTheDirectoryAccountWhenThePatientRegistryFails() throws Exception {
        MS11_STATUS.set(503);
        String username = newUsername();

        register(username, PASSWORD, username + "@example.com")
                .andExpect(status().isServiceUnavailable());

        // MS-11 was tried 3 times (the retry), then the compensation removed the directory account.
        // A 503 does not say whether MS-11 created the profile, so the registration is left to the
        // cleanup, already expired; no email is sent
        assertThat(PROFILE_CALLS).hasSize(3);
        assertThatThrownBy(() -> directoryAccount(username))
                .isInstanceOf(javax.naming.NameNotFoundException.class);
        assertThat(database.sql("""
                        SELECT count(*) FROM email_verifications
                        WHERE username = ? AND verified_at IS NULL AND expires_at <= now()
                        """)
                .param(username).query(Long.class).single()).isOne();
        assertThat(relay.relayDue()).isZero();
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
    void keepsTheEventWhileTheWebhookFailsAndDeliversItLater() throws Exception {
        String username = newUsername();
        register(username, PASSWORD, username + "@example.com").andExpect(status().isCreated());

        WEBHOOK_STATUS.set(503);
        assertThat(relay.relayDue()).isZero();
        Map<String, Object> waiting = database.sql("""
                        SELECT o.status, o.attempts, o.last_error FROM outbox_events o
                        JOIN email_verifications v ON v.account_id = o.aggregate_id
                        WHERE v.username = ?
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

    private ResultActions register(String username, String password, String email)
            throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password
                        + "\",\"email\":\"" + email + "\",\"given_name\":\"Ana\","
                        + "\"family_name\":\"Torres\",\"national_id\":\"1712345678\","
                        + "\"birth_date\":\"1990-03-14\",\"sex\":\"FEMALE\","
                        + "\"home_facility_id\":\"center-a\"}"));
    }

    /** The directory account of a patient, read with the registration account. */
    private static Attributes directoryAccount(String username) throws NamingException {
        InitialDirContext registrar = new InitialDirContext(registrarEnvironment());
        try {
            return registrar.getAttributes("CN=" + username + "," + PATIENTS_OU,
                    new String[] {"userAccountControl", "mail", "employeeNumber", "memberOf"});
        } finally {
            registrar.close();
        }
    }

    /** The objectGUID of a directory account as a UUID, the way Keycloak and MS-01 read it. */
    private static UUID objectGuid(String username) throws NamingException {
        Hashtable<String, String> environment = registrarEnvironment();
        environment.put("java.naming.ldap.attributes.binary", "objectGUID");
        InitialDirContext registrar = new InitialDirContext(environment);
        try {
            byte[] guid = (byte[]) registrar.getAttributes("CN=" + username + "," + PATIENTS_OU,
                    new String[] {"objectGUID"}).get("objectGUID").get();
            // The first three parts are stored little-endian
            ByteBuffer bytes = ByteBuffer.wrap(guid).order(ByteOrder.LITTLE_ENDIAN);
            long high = Integer.toUnsignedLong(bytes.getInt()) << 32
                    | Short.toUnsignedLong(bytes.getShort()) << 16
                    | Short.toUnsignedLong(bytes.getShort());
            return new UUID(high, bytes.order(ByteOrder.BIG_ENDIAN).getLong());
        } finally {
            registrar.close();
        }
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

    /** Plays the internal API of MS-11: remembers each call and answers with MS11_STATUS. */
    private static HttpServer startPatientRegistry() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/internal/v1/patients/", exchange -> {
                exchange.getRequestBody().readAllBytes();
                PROFILE_CALLS.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
                MS11_TOKENS_RECEIVED.add(exchange.getRequestHeaders().getFirst("Authorization"));
                exchange.sendResponseHeaders(
                        "DELETE".equals(exchange.getRequestMethod()) ? 204 : MS11_STATUS.get(), -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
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
