package ec.edu.uce.meditrack.facilities.controller;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.facilities.TestTokens;
import ec.edu.uce.meditrack.facilities.TestcontainersConfiguration;
import ec.edu.uce.meditrack.facilities.model.FacilityStoreUnavailableException;
import ec.edu.uce.meditrack.facilities.repository.FacilityRepository;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** When the database fails the API answers 503 and says nothing about the database. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class FacilityStoreUnavailableTest {

    private static final TestTokens TOKENS = new TestTokens();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FacilityRepository repository;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheKeyServer() {
        TOKENS.stop();
    }

    @Test
    void answers503OnTheListAndHidesTheCause() throws Exception {
        when(repository.findAll(any())).thenThrow(new FacilityStoreUnavailableException(
                new SQLException("connection to db.internal:5432 refused for user ms02")));

        mockMvc.perform(get("/api/v1/facilities")
                        .header("Authorization", "Bearer " + TOKENS.person("PATIENT")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Facility store unavailable"))
                .andExpect(content().string(not(containsString("db.internal"))))
                .andExpect(content().string(not(containsString("ms02"))));
    }

    @Test
    void answers503OnTheDetail() throws Exception {
        when(repository.findById(anyString())).thenThrow(new FacilityStoreUnavailableException(
                new SQLException("timeout")));

        mockMvc.perform(get("/api/v1/facilities/hospital-b")
                        .header("Authorization", "Bearer " + TOKENS.person("PATIENT")))
                .andExpect(status().isServiceUnavailable());
    }
}
