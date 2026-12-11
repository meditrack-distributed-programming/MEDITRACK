package ec.edu.uce.meditrack.identity.adapters.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.identity.TestcontainersConfiguration;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class HealthEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @AfterEach
    void closeTheBreakers() {
        breakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    @Test
    void healthIsPublicAndUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void circuitBreakersArePublicWithTheirState() throws Exception {
        mockMvc.perform(get("/actuator/health/resilience"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.circuitBreakers.details.directory.state")
                        .value("CLOSED"))
                .andExpect(jsonPath(
                        "$.components.circuitBreakers.details.directory-provisioning.state")
                        .value("CLOSED"))
                .andExpect(jsonPath("$.components.circuitBreakers.details.n8n-webhook.state")
                        .value("CLOSED"));
    }

    @Test
    void anOpenBreakerIsReportedButKeepsTheServiceUp() throws Exception {
        breakers.circuitBreaker("directory").transitionToOpenState();

        mockMvc.perform(get("/actuator/health/resilience"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNKNOWN"))
                .andExpect(jsonPath("$.components.circuitBreakers.details.directory.state")
                        .value("OPEN"));
        // The load balancer and the Docker health check read this one
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void otherManagementEndpointsAreRejected() throws Exception {
        mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownPathsAreRejected() throws Exception {
        mockMvc.perform(get("/api/v1/unknown")).andExpect(status().isUnauthorized());
    }
}
