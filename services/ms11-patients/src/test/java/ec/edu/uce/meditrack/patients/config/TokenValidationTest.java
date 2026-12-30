package ec.edu.uce.meditrack.patients.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.patients.TestTokens;
import ec.edu.uce.meditrack.patients.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The service starts, its health is public and only the tokens of the realm of Keycloak open the
 * API. The endpoints of the patients do not exist yet (T62.3), so a request that security lets
 * through answers 404 here; what matters is that it is not 401 or 403.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class TokenValidationTest {

    private static final String PROFILE = "/api/v1/patients/PAT-SYN-0001";
    private static final TestTokens TOKENS = new TestTokens();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheTestRealm(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheTestRealm() {
        TOKENS.stop();
    }

    @Test
    void healthIsPublicAndUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void refusesARequestWithoutTokenOrFromAnotherIssuer() throws Exception {
        mockMvc.perform(get(PROFILE)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(PROFILE).header("Authorization",
                        "Bearer " + TOKENS.fromIssuer("http://localhost:9999/realms/other")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void letsThroughTheRolesOfTheContract() throws Exception {
        // Any person with a MediTrack role may ask; the service decides later what each one sees
        int asPatient = mockMvc.perform(get(PROFILE + "/eligibility")
                        .header("Authorization", "Bearer " + TOKENS.patient("PAT-SYN-0001")))
                .andReturn().getResponse().getStatus();
        assertThat(asPatient).isNotIn(401, 403);

        // Only coordinators and ADMIN change a profile
        int asCoordinator = mockMvc.perform(patch(PROFILE).contentType("application/json")
                        .content("{}")
                        .header("Authorization",
                                "Bearer " + TOKENS.staff("ORIGINATING_COORDINATOR", "center-a")))
                .andReturn().getResponse().getStatus();
        assertThat(asCoordinator).isNotIn(401, 403);
        mockMvc.perform(patch(PROFILE).contentType("application/json").content("{}")
                        .header("Authorization", "Bearer " + TOKENS.patient("PAT-SYN-0001")))
                .andExpect(status().isForbidden());
    }
}
