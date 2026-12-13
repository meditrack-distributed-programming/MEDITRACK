package ec.edu.uce.meditrack.referrals.adapters.web;

import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import ec.edu.uce.meditrack.referrals.TestContainers;
import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * The whole way of a referral, with every real piece: a command writes to PostgreSQL, the relay
 * publishes the event to Kafka, the projector fills OpenSearch, and each role reads it through the
 * API with only what its scope allows.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class ReferralQueryEndpointTest {

    private static final String REFERRALS = "/api/v1/referrals";
    private static final HttpServer MS02 = startCatalog();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheRealBrokerAndSearchEngine(DynamicPropertyRegistry registry) {
        registry.add("meditrack.catalog.base-url", () -> "http://localhost:" + MS02.getAddress().getPort());
        registry.add("meditrack.kafka.bootstrap-servers", TestContainers::kafkaServers);
        registry.add("meditrack.readmodel.bootstrap-servers", TestContainers::kafkaServers);
        registry.add("meditrack.readmodel.opensearch-url", TestContainers::openSearchUrl);
        registry.add("meditrack.outbox.poll-interval", () -> "500ms");
    }

    @AfterAll
    static void stopTheFakeCatalog() {
        MS02.stop(0);
    }

    @Test
    void aCommandBecomesVisibleThroughTheApiAndEachRoleSeesOnlyItsOwnScope() throws Exception {
        String id = JsonPath.read(mockMvc.perform(post(REFERRALS).with(person("ORIGINATING_PHYSICIAN", "sub-p1", "center-a"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"PAT-SYN-0001\",\"destinationFacilityId\":\"hospital-b\","
                                + "\"summary\":\"Suspected fracture of the left tibia\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(post(REFERRALS + "/" + id + "/receive")
                        .with(person("RECEIVING_COORDINATOR", "sub-r1", "hospital-b")))
                .andExpect(status().isOk());

        // The read model is eventually consistent: wait until the projector has both events
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500)).untilAsserted(() ->
                mockMvc.perform(get(REFERRALS + "/" + id).with(person("ORIGINATING_PHYSICIAN", "sub-p1", "center-a")))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("RECEIVED"))
                        .andExpect(jsonPath("$.history.length()").value(2))
                        .andExpect(jsonPath("$.history[0].action").value("SUBMITTED"))
                        .andExpect(jsonPath("$.history[1].fromStatus").value("SUBMITTED")));

        // Its own list, newest change first
        mockMvc.perform(get(REFERRALS).with(person("ORIGINATING_PHYSICIAN", "sub-p1", "center-a")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
        // The coordinators of the two facilities of the referral
        mockMvc.perform(get(REFERRALS + "/search?q=tibia").with(person("RECEIVING_COORDINATOR", "sub-r1", "hospital-b")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
        mockMvc.perform(get(REFERRALS + "/" + id).with(person("ORIGINATING_COORDINATOR", "sub-c1", "center-a")))
                .andExpect(status().isOk());
        // The patient reads it without the summary
        mockMvc.perform(get(REFERRALS + "/" + id).with(patient("PAT-SYN-0001")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.summary").doesNotExist());
        // Everybody else: another physician, another facility, another patient, a supervisor
        mockMvc.perform(get(REFERRALS + "/" + id).with(person("ORIGINATING_PHYSICIAN", "sub-p2", "center-a")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(REFERRALS + "/" + id).with(person("RECEIVING_COORDINATOR", "sub-r9", "hospital-z")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(REFERRALS + "/" + id).with(patient("PAT-SYN-0002")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(REFERRALS).with(patient("PAT-SYN-0002")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get(REFERRALS).with(person("SUPERVISOR", "sub-s1", "center-a")))
                .andExpect(status().isForbidden());
    }

    @Test
    void aBadParameterIsA400AndATokenWithoutTheValueOfItsScopeIsA403() throws Exception {
        RequestPostProcessor physician = person("ORIGINATING_PHYSICIAN", "sub-p1", "center-a");

        mockMvc.perform(get(REFERRALS + "?size=101").with(physician)).andExpect(status().isBadRequest());
        mockMvc.perform(get(REFERRALS + "?status=NOT_A_STATUS").with(physician)).andExpect(status().isBadRequest());
        mockMvc.perform(get(REFERRALS + "/search?q=" + "x".repeat(101)).with(physician)).andExpect(status().isBadRequest());
        mockMvc.perform(get(REFERRALS + "/search?from=yesterday").with(physician)).andExpect(status().isBadRequest());
        mockMvc.perform(get(REFERRALS + "/not-a-uuid").with(physician)).andExpect(status().isBadRequest());
        // A patient account that is not linked to a patient has no scope at all
        mockMvc.perform(get(REFERRALS).with(jwt()
                        .jwt(token -> token.subject("sub-unlinked").claim("roles", List.of("PATIENT")))
                        .authorities(new SimpleGrantedAuthority("ROLE_PATIENT"))))
                .andExpect(status().isForbidden());
    }

    private static RequestPostProcessor person(String role, String subject, String facility) {
        return jwt()
                .jwt(token -> token.subject(subject).tokenValue("token-of-" + subject)
                        .claim("roles", List.of(role)).claim("facility_id", facility))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static RequestPostProcessor patient(String patientId) {
        return jwt()
                .jwt(token -> token.subject("sub-" + patientId).claim("roles", List.of("PATIENT"))
                        .claim("patient_id", patientId))
                .authorities(new SimpleGrantedAuthority("ROLE_PATIENT"));
    }

    /** Plays {@code GET /api/v1/facilities/{id}} of MS-02: two facilities of one network exist. */
    private static HttpServer startCatalog() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/v1/facilities/", exchange -> {
                String id = exchange.getRequestURI().getPath().substring("/api/v1/facilities/".length());
                boolean known = id.equals("center-a") || id.equals("hospital-b");
                byte[] bytes = ("{\"id\":\"" + id + "\",\"name\":\"Facility\",\"networkId\":\"network-north\","
                        + "\"careLevel\":\"HOSPITAL\",\"traumatologyEnabled\":true,\"active\":true}")
                        .getBytes(StandardCharsets.UTF_8);
                try {
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(known ? 200 : 404, known ? bytes.length : -1);
                    if (known) {
                        exchange.getResponseBody().write(bytes);
                    }
                } catch (IOException e) {
                    // The caller went away; nothing else to do
                } finally {
                    exchange.close();
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
