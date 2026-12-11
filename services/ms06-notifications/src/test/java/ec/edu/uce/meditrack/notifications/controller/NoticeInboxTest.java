package ec.edu.uce.meditrack.notifications.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import ec.edu.uce.meditrack.notifications.TestcontainersConfiguration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

/**
 * The inbox against DynamoDB Local. The decoder is replaced so that the token of a request is simply
 * the subject of the caller; the real validation of tokens has its own test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class NoticeInboxTest {

    private static final String INBOX = "/api/v1/notifications";
    // Time ordered: a higher number is a newer notice
    private static final String OLDEST = "01900000-0000-7000-8000-000000000001";
    private static final String MIDDLE = "01900000-0000-7000-8000-000000000002";
    private static final String NEWEST = "01900000-0000-7000-8000-000000000003";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamoDbClient dynamoDb;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    // A new pair of people for every test, so tests do not see each other's notices
    private final String ana = UUID.randomUUID().toString();
    private final String luis = UUID.randomUUID().toString();

    @BeforeEach
    void acceptTheSubjectAsToken() {
        when(jwtDecoder.decode(anyString())).thenAnswer(call -> Jwt
                .withTokenValue(call.getArgument(0))
                .header("alg", "RS256")
                .subject(call.getArgument(0))
                .claim("roles", List.of("PATIENT"))
                .build());
    }

    @Test
    void listsOnlyTheCallersNoticesNewestFirst() throws Exception {
        store(ana, OLDEST, "First");
        store(ana, NEWEST, "Third");
        store(ana, MIDDLE, "Second");
        store(luis, "01900000-0000-7000-8000-000000000009", "Of another person");

        mockMvc.perform(as(ana, get(INBOX)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Third", "Second", "First")))
                .andExpect(jsonPath("$.items[0].id").value(NEWEST))
                .andExpect(jsonPath("$.items[0].type").value("WELCOME"))
                .andExpect(jsonPath("$.items[0].created_at").value("2026-11-29T12:00:00Z"))
                .andExpect(jsonPath("$.items[0].read_at").value(nullValue()))
                .andExpect(jsonPath("$.items[0].recipient_id").doesNotExist())
                .andExpect(jsonPath("$.next_cursor").value(nullValue()));
    }

    @Test
    void answersAnEmptyListToAPersonWithoutNotices() throws Exception {
        mockMvc.perform(as(ana, get(INBOX)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.next_cursor").value(nullValue()));
    }

    @Test
    void pagesTheInboxWithACursor() throws Exception {
        store(ana, OLDEST, "First");
        store(ana, MIDDLE, "Second");
        store(ana, NEWEST, "Third");

        String firstPage = mockMvc.perform(as(ana, get(INBOX).param("limit", "2")))
                .andExpect(jsonPath("$.items[*].title", contains("Third", "Second")))
                .andExpect(jsonPath("$.next_cursor").value(MIDDLE))
                .andReturn().getResponse().getContentAsString();

        String cursor = JsonPath.read(firstPage, "$.next_cursor");
        mockMvc.perform(as(ana, get(INBOX).param("limit", "2").param("cursor", cursor)))
                .andExpect(jsonPath("$.items[*].title", contains("First")))
                .andExpect(jsonPath("$.next_cursor").value(nullValue()));
    }

    @Test
    void offersNoNextPageWhenTheLastOneIsExactlyFull() throws Exception {
        store(ana, OLDEST, "First");
        store(ana, MIDDLE, "Second");

        mockMvc.perform(as(ana, get(INBOX).param("limit", "2")))
                .andExpect(jsonPath("$.items[*].title", contains("Second", "First")))
                .andExpect(jsonPath("$.next_cursor").value(nullValue()));
    }

    @Test
    void doesNotListTheDuplicateGuards() throws Exception {
        store(ana, OLDEST, "First");
        dynamoDb.putItem(request -> request.tableName("meditrack_notifications").item(Map.of(
                "recipient_id", AttributeValue.fromS(ana),
                "item_key", AttributeValue.fromS("dedupe#welcome"))));

        mockMvc.perform(as(ana, get(INBOX)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("First")));
    }

    @Test
    void refusesAWrongLimitOrCursor() throws Exception {
        for (String limit : new String[] {"0", "101", "ten"}) {
            mockMvc.perform(as(ana, get(INBOX).param("limit", limit)))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(as(ana, get(INBOX).param("cursor", "dedupe#welcome")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid cursor"));
    }

    @Test
    void marksANoticeAsReadOnlyOnce() throws Exception {
        store(ana, OLDEST, "First");

        String first = mockMvc.perform(as(ana, patch(INBOX + "/{id}/read", OLDEST)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read_at").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String readAt = JsonPath.read(first, "$.read_at");

        Thread.sleep(20);
        mockMvc.perform(as(ana, patch(INBOX + "/{id}/read", OLDEST)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read_at").value(readAt));
        mockMvc.perform(as(ana, get(INBOX)))
                .andExpect(jsonPath("$.items[0].read_at").value(readAt));
    }

    @Test
    void hidesTheNoticesOfOtherPeople() throws Exception {
        store(ana, OLDEST, "First");

        mockMvc.perform(as(luis, patch(INBOX + "/{id}/read", OLDEST)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Notice not found"));

        // Nothing changed for the owner and nothing was created for the other person
        mockMvc.perform(as(ana, get(INBOX)))
                .andExpect(jsonPath("$.items[0].read_at").value(nullValue()));
        mockMvc.perform(as(luis, get(INBOX))).andExpect(jsonPath("$.items", empty()));
    }

    @Test
    void answersNotFoundForAnUnknownOrMalformedIdentifier() throws Exception {
        mockMvc.perform(as(ana, patch(INBOX + "/{id}/read", NEWEST)))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(ana, patch(INBOX + "/{id}/read", "not-an-id")))
                .andExpect(status().isNotFound());
    }

    @Test
    void requiresATokenForEveryOperation() throws Exception {
        mockMvc.perform(get(INBOX)).andExpect(status().isUnauthorized());
        mockMvc.perform(patch(INBOX + "/{id}/read", OLDEST)).andExpect(status().isUnauthorized());
    }

    @Test
    void describesTheInboxInThePublicOpenApiDocument() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/notifications'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/notifications/{id}/read'].patch").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme")
                        .value("bearer"));
    }

    private static MockHttpServletRequestBuilder as(
            String subject, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + subject);
    }

    /** Writes a notice directly, because creating notices through the API comes later. */
    private void store(String recipient, String id, String title) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("recipient_id", AttributeValue.fromS(recipient));
        item.put("item_key", AttributeValue.fromS("notice#" + id));
        item.put("type", AttributeValue.fromS("WELCOME"));
        item.put("title", AttributeValue.fromS(title));
        item.put("message", AttributeValue.fromS("Synthetic message"));
        item.put("created_at", AttributeValue.fromS("2026-11-29T12:00:00Z"));
        dynamoDb.putItem(request -> request.tableName("meditrack_notifications").item(item));
    }
}
