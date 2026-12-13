package ec.edu.uce.meditrack.facilities.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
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
    void showsEveryFieldOfTheContract() throws Exception {
        read(LIST + "/hospital-b").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("hospital-b"))
                .andExpect(jsonPath("$.name").value("Hospital B"))
                .andExpect(jsonPath("$.networkId").value("network-north"))
                .andExpect(jsonPath("$.careLevel").value("SECONDARY"))
                .andExpect(jsonPath("$.traumatologyEnabled").value(true))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void keepsOnlyTheFacilitiesThatOfferTraumatology() throws Exception {
        read(LIST + "?traumatologyEnabled=true")
                .andExpect(jsonPath("$.items[*].id").value(contains("hospital-b", "hospital-c")));
        read(LIST + "?traumatologyEnabled=false")
                .andExpect(jsonPath("$.items[*].id").value(contains("clinic-d", "center-a")));
    }

    @Test
    void keepsOnlyTheFacilitiesOfOneNetwork() throws Exception {
        read(LIST + "?networkId=network-south")
                .andExpect(jsonPath("$.items[*].id").value(contains("clinic-d", "hospital-c")));
        read(LIST + "?networkId=no-such-network")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").value(empty()));
    }

    @Test
    void combinesTheFilters() throws Exception {
        read(LIST + "?networkId=network-south&traumatologyEnabled=true")
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value("hospital-c"));
    }

    @Test
    void aFilterValueIsNeverTakenAsSql() throws Exception {
        read(LIST + "?networkId=x' OR '1'='1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").value(empty()));
    }

    @Test
    void aDeactivatedFacilityLeavesTheDefaultListButCanStillBeRead() throws Exception {
        jdbc.sql("UPDATE facilities SET active = false WHERE id = 'hospital-c'").update();
        try {
            read(LIST).andExpect(jsonPath("$.items[*].id")
                    .value(contains("clinic-d", "center-a", "hospital-b")));
            read(LIST + "?active=false")
                    .andExpect(jsonPath("$.items[*].id").value(contains("hospital-c")));
            read(LIST + "/hospital-c").andExpect(status().isOk())
                    .andExpect(jsonPath("$.active").value(false));
        } finally {
            jdbc.sql("UPDATE facilities SET active = true WHERE id = 'hospital-c'").update();
        }
    }

    // --- bad requests and missing facilities

    @Test
    void refusesAFilterThatIsNotTrueOrFalse() throws Exception {
        read(LIST + "?active=maybe").andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        read(LIST + "?traumatologyEnabled=maybe").andExpect(status().isBadRequest());
    }

    @Test
    void refusesANetworkThatIsBlankOrTooLong() throws Exception {
        read(LIST + "?networkId=").andExpect(status().isBadRequest());
        read(LIST + "?networkId=" + "a".repeat(41)).andExpect(status().isBadRequest());
    }

    @Test
    void answersNotFoundForAFacilityThatDoesNotExist() throws Exception {
        read(LIST + "/hospital-z").andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Facility not found"));
    }

    @Test
    void answersNotFoundForAnIdThatCannotExist() throws Exception {
        read(LIST + "/Hospital-B").andExpect(status().isNotFound());
        read(LIST + "/ab").andExpect(status().isNotFound());
        read(LIST + "/a--b").andExpect(status().isNotFound());
        read(LIST + "/" + "a".repeat(41)).andExpect(status().isNotFound());
    }

    // --- who may read

    @Test
    void aPatientMayReadTheCatalog() throws Exception {
        mockMvc.perform(get(LIST).header("Authorization", "Bearer " + TOKENS.person("PATIENT")))
                .andExpect(status().isOk());
    }

    @Test
    void aServiceTokenWithTheScopeMayReadTheCatalog() throws Exception {
        mockMvc.perform(get(LIST)
                        .header("Authorization", "Bearer " + TOKENS.service("facilities:read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(4)));
    }

    @Test
    void refusesARequestWithoutToken() throws Exception {
        mockMvc.perform(get(LIST)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(LIST + "/hospital-b")).andExpect(status().isUnauthorized());
    }

    private ResultActions read(String path) throws Exception {
        return mockMvc.perform(
                get(path).header("Authorization", "Bearer " + TOKENS.person("ORIGINATING_PHYSICIAN")));
    }
}
