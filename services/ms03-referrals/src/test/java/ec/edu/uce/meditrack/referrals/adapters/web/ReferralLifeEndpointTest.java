package ec.edu.uce.meditrack.referrals.adapters.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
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
 * The whole life of a referral through the real application and a real PostgreSQL: it is sent,
 * received, returned, corrected, accepted and closed. The tests also check each refusal and, above
 * all, that a refused action leaves the database as it was.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class ReferralLifeEndpointTest {

    private static final String REFERRALS = "/api/v1/referrals";
    private static final String UNKNOWN_FACILITY = "hospital-z";
    private static final HttpServer MS02 = startCatalog();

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

    // --- the whole life

    @Test
    void aReferralIsSentReturnedCorrectedAcceptedAndClosedAndNothingIsLost() throws Exception {
        String id = send();

        act(receiver(), id, "receive", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"));
        act(receiver(), id, "return", "{\"reason\":\"The patient id is missing a digit\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RETURNED"));
        // Another physician of the origin facility corrects it: any of them may
        act(colleague(), id, "resubmit", "{\"summary\":\"Patient id corrected, fracture confirmed\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.summary").value("Patient id corrected, fracture confirmed"));
        act(receiver(), id, "receive", null).andExpect(status().isOk());
        act(receiver(), id, "accept", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        act(originCoordinator(), id, "close", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.version").value(2));

        assertThat(history(id, "action")).containsExactly("SUBMITTED", "RECEIVED", "RETURNED",
                "RESUBMITTED", "RECEIVED", "ACCEPTED", "CLOSED");
        // Version 1 stays readable: its entries keep version 1 after the correction
        assertThat(history(id, "version::text")).containsExactly("1", "1", "1", "2", "2", "2", "2");
        assertThat(jdbc.queryForObject("SELECT reason FROM referral_history "
                + "WHERE referral_id = ?::uuid AND action = 'RETURNED'", String.class, id))
                .isEqualTo("The patient id is missing a digit");
        assertThat(jdbc.queryForList("SELECT event_type FROM outbox_events WHERE aggregate_id = ?::uuid "
                + "ORDER BY sequence_no", String.class, id))
                .containsExactly("ReferralSubmitted", "ReferralReceived", "ReferralReturned",
                        "ReferralResubmitted", "ReferralReceived", "ReferralAccepted", "ReferralClosed");
    }

    // --- what is refused leaves everything as it was

    @Test
    void returningWithoutAReasonIs400AndTheReferralStaysReceived() throws Exception {
        String id = send();
        act(receiver(), id, "receive", null).andExpect(status().isOk());

        act(receiver(), id, "return", "{}").andExpect(status().isBadRequest());
        act(receiver(), id, "return", "{\"reason\":\"   \"}").andExpect(status().isBadRequest());

        assertStays(id, "RECEIVED", 1, 2);
    }

    @Test
    void aCoordinatorOfAnotherFacilityIs403AndTheReferralDoesNotChange() throws Exception {
        String id = send();

        act(person("RECEIVING_COORDINATOR", "hospital-c"), id, "receive", null)
                .andExpect(status().isForbidden());
        act(originCoordinator(), id, "receive", null).andExpect(status().isForbidden());
        assertStays(id, "SUBMITTED", 1, 1);

        act(receiver(), id, "receive", null).andExpect(status().isOk());
        act(person("RECEIVING_COORDINATOR", "hospital-c"), id, "accept", null)
                .andExpect(status().isForbidden());
        assertStays(id, "RECEIVED", 1, 2);
    }

    @Test
    void anActionInTheWrongStatusIs409AndTheReferralDoesNotChange() throws Exception {
        String id = send();

        act(receiver(), id, "accept", null).andExpect(status().isConflict());
        act(receiver(), id, "return", "{\"reason\":\"Too early\"}").andExpect(status().isConflict());
        act(originCoordinator(), id, "close", null).andExpect(status().isConflict());
        act(physician(), id, "resubmit", null).andExpect(status().isConflict());

        assertStays(id, "SUBMITTED", 1, 1);
    }

    @Test
    void onlyAPhysicianOfTheOriginResubmitsAndAWrongDestinationChangesNothing() throws Exception {
        String id = send();
        act(receiver(), id, "receive", null).andExpect(status().isOk());
        act(receiver(), id, "return", "{\"reason\":\"Wrong summary\"}").andExpect(status().isOk());

        act(person("ORIGINATING_PHYSICIAN", "hospital-c"), id, "resubmit", null)
                .andExpect(status().isForbidden());
        act(originCoordinator(), id, "resubmit", null).andExpect(status().isForbidden());
        act(physician(), id, "resubmit", "{\"destinationFacilityId\":\"" + UNKNOWN_FACILITY + "\"}")
                .andExpect(status().isBadRequest());

        assertStays(id, "RETURNED", 1, 3);
    }

    @Test
    void aClosedReferralAcceptsNothingAndAnUnknownOneIs404() throws Exception {
        String id = send();
        act(receiver(), id, "receive", null).andExpect(status().isOk());
        act(receiver(), id, "accept", null).andExpect(status().isOk());
        act(originCoordinator(), id, "close", null).andExpect(status().isOk());

        act(receiver(), id, "receive", null).andExpect(status().isConflict());
        act(receiver(), id, "accept", null).andExpect(status().isConflict());
        act(receiver(), id, "return", "{\"reason\":\"Late\"}").andExpect(status().isConflict());
        act(physician(), id, "resubmit", null).andExpect(status().isConflict());
        act(originCoordinator(), id, "close", null).andExpect(status().isConflict());
        assertStays(id, "CLOSED", 1, 4);

        String unknown = UUID.randomUUID().toString();
        act(receiver(), unknown, "receive", null).andExpect(status().isNotFound());
        act(physician(), unknown, "resubmit", null).andExpect(status().isNotFound());
        act(originCoordinator(), unknown, "close", null).andExpect(status().isNotFound());
    }

    // --- helpers

    /** The physician sends a referral to hospital-b and the test gets its id. */
    private String send() throws Exception {
        String json = "{\"patientId\":\"PAT-SYN-0001\",\"destinationFacilityId\":\"hospital-b\","
                + "\"summary\":\"Suspected fracture of the left tibia\"}";
        String response = mockMvc.perform(post(REFERRALS).with(physician())
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.id");
    }

    private ResultActions act(RequestPostProcessor caller, String id, String action, String json)
            throws Exception {
        var request = post(REFERRALS + "/" + id + "/" + action).with(caller);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mockMvc.perform(request);
    }

    /** A refused action leaves the status, the version and the history as they were. */
    private void assertStays(String id, String status, int version, int historyEntries) {
        assertThat(jdbc.queryForMap("SELECT status, version FROM referrals WHERE id = ?::uuid", id))
                .containsEntry("status", status).containsEntry("version", version);
        assertThat(history(id, "action")).hasSize(historyEntries);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?::uuid",
                Long.class, id)).isEqualTo(historyEntries);
    }

    private List<String> history(String id, String column) {
        return jdbc.queryForList("SELECT " + column + " FROM referral_history "
                + "WHERE referral_id = ?::uuid ORDER BY seq", String.class, id);
    }

    private static RequestPostProcessor physician() {
        return person("sub-physician", "ORIGINATING_PHYSICIAN", "center-a");
    }

    private static RequestPostProcessor colleague() {
        return person("sub-colleague", "ORIGINATING_PHYSICIAN", "center-a");
    }

    private static RequestPostProcessor originCoordinator() {
        return person("ORIGINATING_COORDINATOR", "center-a");
    }

    private static RequestPostProcessor receiver() {
        return person("RECEIVING_COORDINATOR", "hospital-b");
    }

    private static RequestPostProcessor person(String role, String facility) {
        return person("sub-" + role.toLowerCase() + "-" + facility, role, facility);
    }

    private static RequestPostProcessor person(String subject, String role, String facility) {
        return jwt()
                .jwt(token -> token.subject(subject).tokenValue("token-of-" + subject)
                        .claim("roles", List.of(role)).claim("facility_id", facility))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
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
