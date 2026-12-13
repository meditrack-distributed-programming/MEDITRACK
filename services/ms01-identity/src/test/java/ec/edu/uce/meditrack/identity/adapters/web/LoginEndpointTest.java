package ec.edu.uce.meditrack.identity.adapters.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.SignedJWT;
import ec.edu.uce.meditrack.identity.TestcontainersConfiguration;
import ec.edu.uce.meditrack.identity.domain.DirectoryAccount;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** The HTTP contract of the login, with the real database and a simulated directory. */
@SpringBootTest(properties = "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@ExtendWith(OutputCaptureExtension.class)
@Tag("functional")
class LoginEndpointTest {

    private static final String PASSWORD = "Synthetic-Password-1";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DirectoryPort directory;

    @Test
    void returnsATokenThatMustNotBeCached() throws Exception {
        directoryAccepts("physician01");

        String body = signIn("physician01")
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").value(900))
                .andReturn()
                .getResponse()
                .getContentAsString();

        SignedJWT token = SignedJWT.parse(JsonPath.read(body, "$.access_token"));
        assertThat(token.getJWTClaimsSet().getStringListClaim("roles"))
                .containsExactly("ORIGINATING_PHYSICIAN");
    }

    @Test
    void answersEveryRefusalInTheSameWay() throws Exception {
        when(directory.authenticate(any())).thenThrow(new InvalidCredentialsException());
        String wrongPassword = refusal(signIn("physician01"));

        directoryAccepts("mtadmin04");
        String withoutRoles = refusal(signIn("mtadmin04"));

        assertThat(withoutRoles)
                .isEqualTo(wrongPassword)
                .contains("Invalid credentials");
    }

    @Test
    void answers503WhenTheDirectoryCannotAnswer() throws Exception {
        when(directory.authenticate(any()))
                .thenThrow(new DirectoryUnavailableException(new IllegalStateException("down")));

        signIn("physician01")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Sign-in is temporarily unavailable"));
    }

    @Test
    void logsTheAttemptWithoutPasswordOrToken(CapturedOutput output) throws Exception {
        directoryAccepts("physician01");

        String body = signIn("physician01").andReturn().getResponse().getContentAsString();

        assertThat(output)
                .contains("\"event\":\"login_attempt\"")
                .contains("\"username\":\"physician01\"")
                .contains("\"result\":\"SUCCESS\"")
                .contains("correlation_id")
                .doesNotContain(PASSWORD)
                .doesNotContain(JsonPath.<String>read(body, "$.access_token"));
    }

    private void directoryAccepts(String username) {
        // doReturn replaces an earlier refusal without calling the simulated directory
        doReturn(new DirectoryAccount(UUID.randomUUID(), username))
                .when(directory)
                .authenticate(any());
    }

    private ResultActions signIn(String username) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"));
    }

    private static String refusal(ResultActions result) throws Exception {
        return result.andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }
}
