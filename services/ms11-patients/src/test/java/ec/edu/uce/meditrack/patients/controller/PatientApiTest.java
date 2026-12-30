package ec.edu.uce.meditrack.patients.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.patients.TestTokens;
import ec.edu.uce.meditrack.patients.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The profile and eligibility API end to end, with the synthetic patients in a real PostgreSQL. */
@SpringBootTest(properties =
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class PatientApiTest {

    private static final String PATIENTS = "/api/v1/patients/";
    private static final TestTokens TOKENS = new TestTokens();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    @DynamicPropertySource
    static void useTheTestRealm(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheTestRealm() {
        TOKENS.stop();
    }

    @AfterEach
    void restoreTheSyntheticPatient() {
        jdbc.sql("UPDATE patients SET status = 'ACTIVE', phone = '0990000002' "
                + "WHERE patient_id = 'PAT-SYN-0002'").update();
    }

    @Test
    void eligibilityFollowsTheStatusOfThePatient() throws Exception {
        String physician = TOKENS.staff("ORIGINATING_PHYSICIAN", "center-a");

        call(get(PATIENTS + "PAT-SYN-0001/eligibility"), physician)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientId").value("PAT-SYN-0001"))
                .andExpect(jsonPath("$.eligible").value(true));
        // patient04 is INACTIVE, like its disabled account in the directory
        call(get(PATIENTS + "PAT-SYN-0004/eligibility"), physician)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false));
        call(get(PATIENTS + "PAT-SYN-9999/eligibility"), physician)
                .andExpect(status().isNotFound());
    }

    @Test
    void eachPersonSeesOnlyTheProfilesTheyMay() throws Exception {
        String daniela = TOKENS.patient("PAT-SYN-0001");

        call(get(PATIENTS + "PAT-SYN-0001"), daniela)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.givenNames").value("Daniela"))
                .andExpect(jsonPath("$.surnames").value("Guerrero"))
                .andExpect(jsonPath("$.birthDate").value("1990-03-14"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        // Another patient, and the staff of a facility that is not her home facility
        call(get(PATIENTS + "PAT-SYN-0002"), daniela)
                .andExpect(status().isForbidden());
        call(get(PATIENTS + "PAT-SYN-0001"), TOKENS.staff("ORIGINATING_PHYSICIAN", "hospital-c"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aCoordinatorDeactivatesAPatientAndEligibilityAnswersFalse() throws Exception {
        String coordinator = TOKENS.staff("ORIGINATING_COORDINATOR", "center-a");

        call(patch(PATIENTS + "PAT-SYN-0002").contentType("application/json")
                        .content("{\"status\":\"INACTIVE\",\"phone\":\"0991234567\"}"), coordinator)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.phone").value("0991234567"))
                // A field that was not sent keeps its value
                .andExpect(jsonPath("$.email").value("patient02@example.org"));
        call(get(PATIENTS + "PAT-SYN-0002/eligibility"), coordinator)
                .andExpect(jsonPath("$.eligible").value(false));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }
}
