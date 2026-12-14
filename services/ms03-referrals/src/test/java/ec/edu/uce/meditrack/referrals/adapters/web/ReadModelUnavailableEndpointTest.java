package ec.edu.uce.meditrack.referrals.adapters.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** With no OpenSearch configured the queries answer 503, with a code that names the cause. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class ReadModelUnavailableEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void aSearchEngineThatIsNotThereIsA503WithoutAnyInternalDetail() throws Exception {
        mockMvc.perform(get("/api/v1/referrals").with(jwt()
                        .jwt(token -> token.subject("sub-p1").claim("roles", List.of("ORIGINATING_PHYSICIAN"))
                                .claim("facility_id", "center-a"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ORIGINATING_PHYSICIAN"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("READ_MODEL_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value("The referrals cannot be read now. Try again in a moment"));
    }
}
