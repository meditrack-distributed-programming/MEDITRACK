package ec.edu.uce.meditrack.patients.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

/**
 * The steps of the registration Saga that MS-01 calls, end to end with a real PostgreSQL: the
 * profile is created once however many times the step is repeated, an identity card cannot be
 * registered twice, and only the service token of MS-01 opens the internal API.
 */
@SpringBootTest(properties = {
    "spring.flyway.locations=classpath:db/migration,classpath:db/seed",
    "meditrack.internal.token=" + InternalPatientApiTest.SERVICE_TOKEN
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class InternalPatientApiTest {

    static final String SERVICE_TOKEN = "test-token-of-ms01-for-the-saga";
    private static final String INTERNAL = "/internal/v1/patients/";
    private static final String NEW_PATIENT = "PAT-REG-0A1B2C3D4E";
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
    void removeTheRegisteredPatients() {
        jdbc.sql("DELETE FROM patients WHERE patient_id LIKE 'PAT-REG-%'").update();
    }

    @Test
    void theStepAndItsCompensationCanBeRepeated() throws Exception {
        String body = profile("1712345678");

        mockMvc.perform(put(INTERNAL + NEW_PATIENT).header("Authorization", "Bearer " + SERVICE_TOKEN)
                        .header("X-Correlation-Id", "saga-test-1")
                        .contentType("application/json").content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-Id", "saga-test-1"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.homeFacilityId").value("center-a"));
        // MS-01 did not receive the answer and retries: same profile, nothing new
        mockMvc.perform(put(INTERNAL + NEW_PATIENT).header("Authorization", "Bearer " + SERVICE_TOKEN)
                        .contentType("application/json").content(body))
                .andExpect(status().isOk());
        assertThat(profilesOf(NEW_PATIENT)).isEqualTo(1);

        // The compensation, also repeated
        mockMvc.perform(delete(INTERNAL + NEW_PATIENT).header("Authorization", "Bearer " + SERVICE_TOKEN))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete(INTERNAL + NEW_PATIENT).header("Authorization", "Bearer " + SERVICE_TOKEN))
                .andExpect(status().isNoContent());
        assertThat(profilesOf(NEW_PATIENT)).isZero();
    }

    @Test
    void anIdentityCardIsRegisteredOnceAndSyntheticPatientsAreNotTouched() throws Exception {
        // 9900000001 is the identity card of the synthetic patient Daniela Guerrero
        mockMvc.perform(put(INTERNAL + NEW_PATIENT).header("Authorization", "Bearer " + SERVICE_TOKEN)
                        .contentType("application/json").content(profile("9900000001")))
                .andExpect(status().isConflict());
        assertThat(profilesOf(NEW_PATIENT)).isZero();

        mockMvc.perform(delete(INTERNAL + "PAT-SYN-0001").header("Authorization", "Bearer " + SERVICE_TOKEN))
                .andExpect(status().isForbidden());
        assertThat(profilesOf("PAT-SYN-0001")).isEqualTo(1);
    }

    @Test
    void onlyTheServiceTokenOfMs01OpensTheInternalApi() throws Exception {
        String body = profile("1712345678");

        mockMvc.perform(put(INTERNAL + NEW_PATIENT).contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put(INTERNAL + NEW_PATIENT).header("Authorization", "Bearer wrong-token")
                        .contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        // Not even the administrator: the internal API is for MS-01 only
        mockMvc.perform(put(INTERNAL + NEW_PATIENT)
                        .header("Authorization", "Bearer " + TOKENS.staff("ADMIN", null))
                        .contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        assertThat(profilesOf(NEW_PATIENT)).isZero();
    }

    private static String profile(String nationalId) {
        return """
                {"nationalId":"%s","givenNames":"Ana","surnames":"Torres",
                 "birthDate":"1995-06-01","sex":"FEMALE","email":"ana.torres@example.org",
                 "homeFacilityId":"center-a"}
                """.formatted(nationalId);
    }

    private long profilesOf(String patientId) {
        return jdbc.sql("SELECT count(*) FROM patients WHERE patient_id = :id")
                .param("id", patientId).query(Long.class).single();
    }
}
