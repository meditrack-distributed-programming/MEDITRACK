package ec.edu.uce.meditrack.facilities.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.facilities.TestTokens;
import ec.edu.uce.meditrack.facilities.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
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

/** Changing the catalog end to end: only ADMIN, validated bodies, no delete, real PostgreSQL. */
@SpringBootTest(properties =
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class FacilityAdminApiTest {

    private static final String LIST = "/api/v1/facilities";
    private static final String CLINIC_E = """
            {"id":"clinic-e","name":"Clinic E","networkId":"network-south",
             "careLevel":"PRIMARY","traumatologyEnabled":false}""";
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

    @AfterEach
    void removeWhatTheTestAdded() {
        // The tests add their own facilities and leave the synthetic catalog as it was
        jdbc.sql("DELETE FROM facilities WHERE id NOT IN "
                + "('center-a', 'hospital-b', 'hospital-c', 'clinic-d')").update();
    }

    // --- create

    @Test
    void anAdminAddsAFacilityAndItIsActive() throws Exception {
        admin(post(LIST), CLINIC_E)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/facilities/clinic-e"))
                .andExpect(jsonPath("$.id").value("clinic-e"))
                .andExpect(jsonPath("$.name").value("Clinic E"))
                .andExpect(jsonPath("$.networkId").value("network-south"))
                .andExpect(jsonPath("$.careLevel").value("PRIMARY"))
                .andExpect(jsonPath("$.traumatologyEnabled").value(false))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(withToken(get(LIST + "/clinic-e"), TOKENS.person("PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Clinic E"));
        mockMvc.perform(withToken(get(LIST), TOKENS.person("PATIENT")))
                .andExpect(jsonPath("$.items[*].id").value(hasItem("clinic-e")));
    }

    @Test
    void storesTextAsTextAndNeverAsSql() throws Exception {
        String name = "Clinic'); DROP TABLE facilities;--";
        admin(post(LIST), CLINIC_E.replace("Clinic E", name)).andExpect(status().isCreated());

        assertThat(jdbc.sql("SELECT name FROM facilities WHERE id = 'clinic-e'")
                .query(String.class).single()).isEqualTo(name);
    }

    @Test
    void refusesAFacilityWhoseIdIsTaken() throws Exception {
        admin(post(LIST), CLINIC_E.replace("clinic-e", "hospital-b").replace("Clinic E", "Other"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Facility already exists"));

        // The existing facility was not touched
        assertThat(jdbc.sql("SELECT name FROM facilities WHERE id = 'hospital-b'")
                .query(String.class).single()).isEqualTo("Hospital B");
    }

    @Test
    void refusesABodyThatBreaksTheContract() throws Exception {
        List<String> wrongBodies = List.of(
                "{}",
                CLINIC_E.replace("\"id\":\"clinic-e\",", ""),
                CLINIC_E.replace("clinic-e", "Clinic-E"),
                CLINIC_E.replace("clinic-e", "ab"),
                CLINIC_E.replace("clinic-e", "a--b"),
                CLINIC_E.replace("clinic-e", "a".repeat(41)),
                CLINIC_E.replace("Clinic E", "   "),
                CLINIC_E.replace("Clinic E", "a".repeat(121)),
                CLINIC_E.replace("network-south", ""),
                CLINIC_E.replace("network-south", "n".repeat(41)),
                CLINIC_E.replace("PRIMARY", "QUATERNARY"),
                CLINIC_E.replace("\"traumatologyEnabled\":false", "\"traumatologyEnabled\":null"),
                CLINIC_E.replace("false}", "false,\"active\":false}"),
                "not json");
        for (String body : wrongBodies) {
            admin(post(LIST), body).andExpect(status().isBadRequest());
        }
        assertThat(jdbc.sql("SELECT count(*) FROM facilities").query(Integer.class).single())
                .isEqualTo(4);
    }

    // --- change and deactivate

    @Test
    void changesOnlyTheFieldsThatAreSent() throws Exception {
        admin(patch(LIST + "/hospital-b"), "{\"name\":\"Hospital B Norte\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Hospital B Norte"))
                .andExpect(jsonPath("$.networkId").value("network-north"))
                .andExpect(jsonPath("$.careLevel").value("SECONDARY"))
                .andExpect(jsonPath("$.traumatologyEnabled").value(true))
                .andExpect(jsonPath("$.active").value(true));
        admin(patch(LIST + "/hospital-b"), "{\"name\":\"Hospital B\",\"careLevel\":\"TERTIARY\","
                + "\"networkId\":\"network-south\",\"traumatologyEnabled\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.careLevel").value("TERTIARY"))
                .andExpect(jsonPath("$.networkId").value("network-south"))
                .andExpect(jsonPath("$.traumatologyEnabled").value(false));
        // Put the synthetic facility back as the seed has it
        admin(patch(LIST + "/hospital-b"), "{\"careLevel\":\"SECONDARY\","
                + "\"networkId\":\"network-north\",\"traumatologyEnabled\":true}")
                .andExpect(status().isOk());
    }

    @Test
    void deactivatingHidesTheFacilityFromTheListButKeepsItReadable() throws Exception {
        admin(post(LIST), CLINIC_E).andExpect(status().isCreated());

        admin(patch(LIST + "/clinic-e"), "{\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(withToken(get(LIST), TOKENS.person("PATIENT")))
                .andExpect(jsonPath("$.items[*].id").value(not(hasItem("clinic-e"))));
        mockMvc.perform(withToken(get(LIST + "?active=false"), TOKENS.person("PATIENT")))
                .andExpect(jsonPath("$.items[*].id").value(contains("clinic-e")));
        mockMvc.perform(withToken(get(LIST + "/clinic-e"), TOKENS.person("PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Clinic E"));

        admin(patch(LIST + "/clinic-e"), "{\"active\":true}")
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void recordsWhenTheFacilityWasChanged() throws Exception {
        admin(post(LIST), CLINIC_E).andExpect(status().isCreated());
        admin(patch(LIST + "/clinic-e"), "{\"name\":\"Clinic E2\"}").andExpect(status().isOk());

        assertThat(jdbc.sql("SELECT updated_at > created_at FROM facilities WHERE id = 'clinic-e'")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void refusesAChangeThatBreaksTheContract() throws Exception {
        List<String> wrongBodies = List.of(
                "{}",
                "{\"name\":null}",
                "{\"id\":\"another-id\"}",
                "{\"name\":\"Hospital B\",\"id\":\"another-id\"}",
                "{\"name\":\"   \"}",
                "{\"name\":\"" + "a".repeat(121) + "\"}",
                "{\"networkId\":\"\"}",
                "{\"careLevel\":\"QUATERNARY\"}",
                "{\"active\":\"maybe\"}",
                "{\"surprise\":true}");
        for (String body : wrongBodies) {
            admin(patch(LIST + "/hospital-b"), body).andExpect(status().isBadRequest());
        }
        assertThat(jdbc.sql("SELECT name FROM facilities WHERE id = 'hospital-b'")
                .query(String.class).single()).isEqualTo("Hospital B");
    }

    @Test
    void answersNotFoundWhenTheFacilityToChangeDoesNotExist() throws Exception {
        admin(patch(LIST + "/hospital-z"), "{\"active\":false}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Facility not found"));
        admin(patch(LIST + "/Hospital-B"), "{\"active\":false}").andExpect(status().isNotFound());
    }

    // --- who may change

    @Test
    void everyoneButAnAdminIsRefused() throws Exception {
        List<String> tokens = List.of(
                TOKENS.person("ORIGINATING_PHYSICIAN"), TOKENS.person("ORIGINATING_COORDINATOR"),
                TOKENS.person("RECEIVING_COORDINATOR"), TOKENS.person("PATIENT"),
                TOKENS.person("SUPERVISOR"), TOKENS.service("facilities:read"));
        for (String token : tokens) {
            mockMvc.perform(withToken(post(LIST), token).contentType("application/json")
                            .content(CLINIC_E))
                    .andExpect(status().isForbidden());
            mockMvc.perform(withToken(patch(LIST + "/hospital-b"), token)
                            .contentType("application/json").content("{\"active\":false}"))
                    .andExpect(status().isForbidden());
        }
        assertThat(jdbc.sql("SELECT count(*) FROM facilities").query(Integer.class).single())
                .isEqualTo(4);
        assertThat(jdbc.sql("SELECT active FROM facilities WHERE id = 'hospital-b'")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void refusesARequestWithoutToken() throws Exception {
        mockMvc.perform(post(LIST).contentType("application/json").content(CLINIC_E))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch(LIST + "/hospital-b").contentType("application/json")
                        .content("{\"active\":false}"))
                .andExpect(status().isUnauthorized());
    }

    // --- helpers

    private ResultActions admin(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String body) throws Exception {
        return mockMvc.perform(withToken(request, TOKENS.person("ADMIN"))
                .contentType("application/json").content(body));
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder withToken(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String token) {
        return request.header("Authorization", "Bearer " + token);
    }
}
