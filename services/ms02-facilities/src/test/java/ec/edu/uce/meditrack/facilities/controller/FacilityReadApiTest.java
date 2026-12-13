package ec.edu.uce.meditrack.facilities.controller;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.facilities.TestTokens;
import ec.edu.uce.meditrack.facilities.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterAll;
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

/** Reading the catalog end to end: real token checks, real PostgreSQL, the synthetic catalog. */
@SpringBootTest(properties =
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class FacilityReadApiTest {

    private static final String LIST = "/api/v1/facilities";
    private static final TestTokens TOKENS = new TestTokens();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheKeyServer() {
        TOKENS.stop();
    }

    // --- the list

    @Test
    void listsTheActiveFacilitiesOrderedByName() throws Exception {
        read(LIST).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id")
                        .value(contains("clinic-d", "center-a", "hospital-b", "hospital-c")));
    }

    @Test
    void keepsOnlyTheFacilitiesThatOfferTraumatology() throws Exception {
        read(LIST + "?traumatologyEnabled=true")
                .andExpect(jsonPath("$.items[*].id").value(contains("hospital-b", "hospital-c")));
        read(LIST + "?traumatologyEnabled=false")
                .andExpect(jsonPath("$.items[*].id").value(contains("clinic-d", "center-a")));
    }

    // --- bad requests and missing facilities

    @Test
    void answersNotFoundForAFacilityThatDoesNotExist() throws Exception {
        read(LIST + "/hospital-z").andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Facility not found"));
    }

    // --- who may read

    private ResultActions read(String path) throws Exception {
        return mockMvc.perform(
                get(path).header("Authorization", "Bearer " + TOKENS.person("ORIGINATING_PHYSICIAN")));
    }
}
