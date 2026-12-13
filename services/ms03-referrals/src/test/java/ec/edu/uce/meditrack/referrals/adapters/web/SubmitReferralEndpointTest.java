package ec.edu.uce.meditrack.referrals.adapters.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Sends referrals through the real application, a real PostgreSQL and a small HTTP server that plays
 * MS-02. It checks what the physician gets and, above all, what stays in the database.
 */
@SpringBootTest(properties = {
    "meditrack.catalog.connect-timeout=500ms", "meditrack.catalog.read-timeout=700ms",
    // Here the failures of MS-02 are on purpose; a wide window keeps the circuit from opening
    "meditrack.catalog.circuit-breaker.window-size=100"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class SubmitReferralEndpointTest {

    private static final String REFERRALS = "/api/v1/referrals";

    /** What the fake catalog answers for each facility id: a status and a body, or a delay. */
    private static final Map<String, Answer> CATALOG = new ConcurrentHashMap<>();
    private static final List<String> TOKENS_RECEIVED = new CopyOnWriteArrayList<>();
    private static final HttpServer MS02 = startCatalog();

    private record Answer(int status, String body, long delayMillis) {}

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void useTheFakeCatalog(DynamicPropertyRegistry registry) {
        registry.add("meditrack.catalog.base-url", () -> "http://localhost:" + MS02.getAddress().getPort());
    }

    @AfterAll
    static void stopTheFakeCatalog() {
        MS02.stop(0);
    }

    @BeforeEach
    void facilities() {
        CATALOG.clear();
        TOKENS_RECEIVED.clear();
        facility("center-a", "network-north", true, true);
        facility("hospital-b", "network-north", true, true);
        facility("clinic-south", "network-south", true, true);
    }

    // --- the happy path

    @Test
    void aPhysicianSendsAReferralAndItIsStoredWithItsHistoryAndEvent() throws Exception {
        long referralsBefore = count("referrals");

        String id = submit(physician(), body("PAT-SYN-0001", "hospital-b", null))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith(REFERRALS + "/")))
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.referralType").value("INTERNAL"))
                .andExpect(jsonPath("$.originFacilityId").value("center-a"))
                .andExpect(jsonPath("$.physicianSubject").value("sub-physician"))
                .andExpect(jsonPath("$.receiptDeadline").exists())
                .andReturn().getResponse().getContentAsString();

        assertThat(count("referrals")).isEqualTo(referralsBefore + 1);
        String referralId = id.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        assertThat(jdbc.queryForList(
                "SELECT action FROM referral_history WHERE referral_id = ?::uuid", String.class, referralId))
                .containsExactly("SUBMITTED");
        assertThat(jdbc.queryForObject(
                "SELECT payload->'payload'->>'status' FROM outbox_events WHERE aggregate_id = ?::uuid "
                        + "AND event_type = 'ReferralSubmitted'", String.class, referralId))
                .isEqualTo("SUBMITTED");
    }

    @Test
    void theCatalogReceivesTheTokenOfTheCaller() throws Exception {
        submit(physician(), body("PAT-SYN-0001", "hospital-b", null)).andExpect(status().isCreated());

        assertThat(TOKENS_RECEIVED).isNotEmpty().allMatch("Bearer token-of-the-physician"::equals);
    }

    @Test
    void aDestinationInAnotherNetworkMakesTheReferralExternal() throws Exception {
        submit(physician(), body("PAT-SYN-0001", "clinic-south", "AUTH-2026-0042"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.referralType").value("EXTERNAL"))
                .andExpect(jsonPath("$.authorizationCode").value("AUTH-2026-0042"));
    }

    // --- what is refused, and what stays in the database

    @Test
    void refusesWhatTheContractDoesNotAllowAndStoresNothing() throws Exception {
        long referrals = count("referrals");
        long events = count("outbox_events");

        submit(physician(), body("PAT-SYN-0001", "clinic-south", null))
                .andExpect(status().isBadRequest());
        submit(physician(), body("PAT-SYN-0001", "center-a", null))
                .andExpect(status().isBadRequest());
        submit(physician(), body("1234", "hospital-b", null))
                .andExpect(status().isBadRequest());
        submit(physician(), body("PAT-SYN-0001", "hospital-b", "bad"))
                .andExpect(status().isBadRequest());
        submit(physician(), "{\"patientId\":\"PAT-SYN-0001\",\"destinationFacilityId\":\"hospital-b\","
                + "\"summary\":\"x\",\"surprise\":1}")
                .andExpect(status().isBadRequest());
        submit(physician(), "{\"destinationFacilityId\":\"hospital-b\",\"summary\":\"x\"}")
                .andExpect(status().isBadRequest());

        assertThat(count("referrals")).isEqualTo(referrals);
        assertThat(count("outbox_events")).isEqualTo(events);
    }

    @Test
    void refusesADestinationThatCannotReceiveAndStoresNothing() throws Exception {
        long referrals = count("referrals");
        facility("hospital-b", "network-north", false, true);
        facility("hospital-c", "network-north", true, false);

        submit(physician(), body("PAT-SYN-0001", "hospital-b", null))
                .andExpect(status().isBadRequest());
        submit(physician(), body("PAT-SYN-0001", "hospital-c", null))
                .andExpect(status().isBadRequest());
        submit(physician(), body("PAT-SYN-0001", "hospital-z", null))
                .andExpect(status().isBadRequest());

        assertThat(count("referrals")).isEqualTo(referrals);
    }

    @Test
    void whoIsNotAPhysicianIsForbiddenAndTheCatalogIsNotAsked() throws Exception {
        long referrals = count("referrals");

        submit(person("ORIGINATING_COORDINATOR", "center-a"), body("PAT-SYN-0001", "hospital-b", null))
                .andExpect(status().isForbidden());
        submit(person("PATIENT", "center-a"), body("PAT-SYN-0001", "hospital-b", null))
                .andExpect(status().isForbidden());

        assertThat(count("referrals")).isEqualTo(referrals);
        assertThat(TOKENS_RECEIVED).isEmpty();
    }

    // --- MS-02 fails

    @Test
    void whenTheCatalogIsSlowTheAnswerIs503AndNothingIsStored() throws Exception {
        long referrals = count("referrals");
        long events = count("outbox_events");
        CATALOG.put("hospital-b", new Answer(200, "{}", 3_000));

        submit(physician(), body("PAT-SYN-0001", "hospital-b", null))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("FACILITY_CATALOG_UNAVAILABLE"));

        assertThat(count("referrals")).isEqualTo(referrals);
        assertThat(count("outbox_events")).isEqualTo(events);
    }

    @Test
    void whenTheCatalogFailsOrRefusesTheTokenTheAnswerIs503() throws Exception {
        long referrals = count("referrals");
        CATALOG.put("hospital-b", new Answer(500, "", 0));
        submit(physician(), body("PAT-SYN-0001", "hospital-b", null))
                .andExpect(status().isServiceUnavailable());

        CATALOG.put("hospital-b", new Answer(403, "", 0));
        submit(physician(), body("PAT-SYN-0001", "hospital-b", null))
                .andExpect(status().isServiceUnavailable());

        assertThat(count("referrals")).isEqualTo(referrals);
    }

    // --- helpers

    private ResultActions submit(RequestPostProcessor caller, String json) throws Exception {
        return mockMvc.perform(post(REFERRALS).with(caller)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(String patient, String destination, String code) {
        return "{\"patientId\":\"" + patient + "\",\"destinationFacilityId\":\"" + destination + "\","
                + (code == null ? "" : "\"authorizationCode\":\"" + code + "\",")
                + "\"summary\":\"Suspected fracture of the left tibia\"}";
    }

    private static RequestPostProcessor physician() {
        return person("ORIGINATING_PHYSICIAN", "center-a");
    }

    private static RequestPostProcessor person(String role, String facility) {
        String subject = role.equals("ORIGINATING_PHYSICIAN") ? "sub-physician" : "sub-" + role.toLowerCase();
        String tokenValue = role.equals("ORIGINATING_PHYSICIAN")
                ? "token-of-the-physician" : "token-of-" + role.toLowerCase();
        return jwt()
                .jwt(token -> token.subject(subject).tokenValue(tokenValue)
                        .claim("roles", List.of(role)).claim("facility_id", facility))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private static void facility(String id, String network, boolean active, boolean traumatology) {
        CATALOG.put(id, new Answer(200, "{\"id\":\"" + id + "\",\"name\":\"Facility\",\"networkId\":\""
                + network + "\",\"careLevel\":\"HOSPITAL\",\"traumatologyEnabled\":" + traumatology
                + ",\"active\":" + active + "}", 0));
    }

    /** Plays {@code GET /api/v1/facilities/{id}} of MS-02. */
    private static HttpServer startCatalog() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/v1/facilities/", exchange -> {
                String id = exchange.getRequestURI().getPath().substring("/api/v1/facilities/".length());
                String authorization = exchange.getRequestHeaders().getFirst("Authorization");
                TOKENS_RECEIVED.add(authorization == null ? "" : authorization);
                Answer answer = CATALOG.getOrDefault(id, new Answer(404, "", 0));
                try {
                    if (answer.delayMillis() > 0) {
                        Thread.sleep(answer.delayMillis());
                    }
                    byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(answer.status(), bytes.length == 0 ? -1 : bytes.length);
                    if (bytes.length > 0) {
                        exchange.getResponseBody().write(bytes);
                    }
                } catch (InterruptedException | IOException e) {
                    // The caller gave up waiting, which is what the timeout tests want
                } finally {
                    exchange.close();
                }
            });
            // One thread per request: a slow answer must not hold back the next test
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
