package ec.edu.uce.meditrack.notifications.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.edu.uce.meditrack.notifications.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Creation of notices against DynamoDB Local. The decoder is replaced: the token {@code n8n} is the
 * service token with {@code notifications:create}, {@code other-service} is a service token with
 * another scope, and any other token is a patient whose subject is the token itself. The real
 * validation of tokens has its own test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class NoticeCreationTest {

    private static final String INTERNAL = "/internal/v1/notices";
    private static final String INBOX = "/api/v1/notifications";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    // A new patient for every test, so tests do not see each other's notices
    private final String patient = UUID.randomUUID().toString();
    private final String key = "welcome:" + patient;

    @BeforeEach
    void decodeTheTestTokens() {
        when(jwtDecoder.decode(anyString())).thenAnswer(call -> {
            String token = call.getArgument(0);
            Jwt.Builder jwt = Jwt.withTokenValue(token).header("alg", "RS256");
            return switch (token) {
                case "n8n" -> jwt.subject("service:n8n")
                        .claim("scope", "notifications:create").build();
                case "other-service" -> jwt.subject("service:other")
                        .claim("scope", "accounts:read").build();
                default -> jwt.subject(token).claim("roles", List.of("PATIENT")).build();
            };
        });
    }

    @Test
    void createsANoticeThatReachesTheInboxOfTheRecipient() throws Exception {
        mockMvc.perform(create("n8n", key, welcome(patient)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.recipient_id").value(patient))
                .andExpect(jsonPath("$.type").value("WELCOME"))
                .andExpect(jsonPath("$.title").value("Welcome to MediTrack"))
                .andExpect(jsonPath("$.created_at").isNotEmpty());

        mockMvc.perform(get(INBOX).header("Authorization", "Bearer " + patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].title").value("Welcome to MediTrack"))
                .andExpect(jsonPath("$.items[0].read_at")
                        .value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void returnsTheSameNoticeForARepeatedRequestAndCreatesOnlyOne() throws Exception {
        String first = mockMvc.perform(create("n8n", key, welcome(patient)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(create("n8n", key, welcome(patient)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")))
                .andExpect(jsonPath("$.created_at")
                        .value((String) JsonPath.read(first, "$.created_at")));

        mockMvc.perform(get(INBOX).header("Authorization", "Bearer " + patient))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void refusesTheSameKeyWithADifferentContent() throws Exception {
        mockMvc.perform(create("n8n", key, welcome(patient))).andExpect(status().isCreated());

        mockMvc.perform(create("n8n", key, welcome(patient).replace("sign in", "log in")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail")
                        .value("Idempotency-Key already used with a different request"));

        mockMvc.perform(get(INBOX).header("Authorization", "Bearer " + patient))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    private static MockHttpServletRequestBuilder create(String token, String key, String body) {
        MockHttpServletRequestBuilder request = post(INTERNAL)
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(body);
        return key == null ? request : request.header("Idempotency-Key", key);
    }

    private static String welcome(String recipient) {
        return "{\"recipient_id\":\"" + recipient + "\",\"type\":\"WELCOME\","
                + "\"title\":\"Welcome to MediTrack\","
                + "\"message\":\"Your account is active. You can now sign in.\"}";
    }
}
