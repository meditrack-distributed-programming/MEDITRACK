package ec.edu.uce.meditrack.referrals.adapters.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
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

/**
 * MS-02 is down: after repeated failures the circuit opens, the next answer is immediate and MS-02
 * is no longer called, nothing is stored, and the state is visible in the health endpoint.
 */
@SpringBootTest(properties = "meditrack.catalog.circuit-breaker.window-size=4")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class CatalogCircuitBreakerEndpointTest {

    private static final AtomicInteger HITS = new AtomicInteger();
    /** An MS-02 that always answers 500 and counts how many times it was asked. */
    private static final HttpServer MS02 = startBrokenCatalog();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void useTheBrokenCatalog(DynamicPropertyRegistry registry) {
        registry.add("meditrack.catalog.base-url", () -> "http://localhost:" + MS02.getAddress().getPort());
    }

    @AfterAll
    static void stopTheCatalog() {
        MS02.stop(0);
    }

    @Test
    void afterRepeatedFailuresTheCircuitOpensAndTheAnswerIsImmediate() throws Exception {
        long referrals = jdbc.queryForObject("SELECT count(*) FROM referrals", Long.class);

        // Four questions fail (each one is tried twice) and fill the window of the breaker
        for (int i = 0; i < 4; i++) {
            submit().andExpect(status().isServiceUnavailable());
        }
        int hitsWhenItOpened = HITS.get();
        assertThat(hitsWhenItOpened).isEqualTo(8);

        long start = System.nanoTime();
        submit().andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("FACILITY_CATALOG_UNAVAILABLE"));
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertThat(HITS.get()).as("MS-02 is not called while the circuit is open").isEqualTo(hitsWhenItOpened);
        assertThat(millis).as("the answer does not wait for MS-02").isLessThan(500);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM referrals", Long.class)).isEqualTo(referrals);
        mockMvc.perform(get("/actuator/health/resilience"))
                .andExpect(jsonPath("$.components.circuitBreakers.details['facility-catalog'].state")
                        .value("OPEN"));
    }

    private org.springframework.test.web.servlet.ResultActions submit() throws Exception {
        return mockMvc.perform(post("/api/v1/referrals")
                .with(jwt().jwt(token -> token.subject("sub-physician").tokenValue("token")
                                .claim("roles", List.of("ORIGINATING_PHYSICIAN")).claim("facility_id", "center-a"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ORIGINATING_PHYSICIAN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"PAT-SYN-0001\",\"destinationFacilityId\":\"hospital-b\","
                        + "\"summary\":\"Suspected fracture of the left tibia\"}"));
    }

    private static HttpServer startBrokenCatalog() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                HITS.incrementAndGet();
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
