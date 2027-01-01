package ec.edu.uce.meditrack.audit.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.audit.TestTokens;
import ec.edu.uce.meditrack.audit.TestcontainersConfiguration;
import ec.edu.uce.meditrack.audit.model.AuditRecord;
import ec.edu.uce.meditrack.audit.repository.AuditRecordRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The query API with a real PostgreSQL: who may read the trail, and in which order it comes. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class AuditApiTest {

    private static final TestTokens TOKENS = new TestTokens();
    private static final Instant T0 = Instant.parse("2026-12-31T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditRecordRepository records;

    @DynamicPropertySource
    static void useTheTestRealm(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheTestRealm() {
        TOKENS.stop();
    }

    @Test
    void anAuditorReadsTheTrailOfAReferralOldestFirst() throws Exception {
        String referral = UUID.randomUUID().toString();
        // Recorded out of order, as events of several partitions can arrive
        append(referral, "REFERRAL_ACCEPTED", "RECEIVING_COORDINATOR", T0.plusSeconds(120), "req-2");
        append(referral, "REFERRAL_SUBMITTED", "ORIGINATING_PHYSICIAN", T0, "req-1");
        append(referral, "REFERRAL_RECEIVED", "RECEIVING_COORDINATOR", T0.plusSeconds(60), "req-3");

        search("resourceId=" + referral + "&size=2", TOKENS.staff("AUDITOR", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].action").value("REFERRAL_SUBMITTED"))
                .andExpect(jsonPath("$.items[0].actorRole").value("ORIGINATING_PHYSICIAN"))
                .andExpect(jsonPath("$.items[1].action").value("REFERRAL_RECEIVED"))
                .andExpect(jsonPath("$.hasMore").value(true));
        // The administrator may read it too; the last page has the rest
        search("resourceId=" + referral + "&size=2&page=1", TOKENS.staff("ADMIN", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("REFERRAL_ACCEPTED"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void onlyAuditorsAndAdministratorsMayReadTheTrail() throws Exception {
        String referral = UUID.randomUUID().toString();
        search("resourceId=" + referral, TOKENS.staff("ORIGINATING_PHYSICIAN", "center-a"))
                .andExpect(status().isForbidden());
        search("resourceId=" + referral, TOKENS.staff("SUPERVISOR", "center-a"))
                .andExpect(status().isForbidden());
        search("resourceId=" + referral, TOKENS.patient("PAT-SYN-0001"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit?resourceId=" + referral)).andExpect(status().isUnauthorized());
    }

    @Test
    void aRequestIsFollowedByItsCorrelationIdAndASearchNeedsOneFilter() throws Exception {
        String correlation = "req-" + UUID.randomUUID();
        append(UUID.randomUUID().toString(), "REFERRAL_RESUBMITTED", "ORIGINATING_PHYSICIAN", T0, correlation);
        String auditor = TOKENS.staff("AUDITOR", null);

        search("correlationId=" + correlation, auditor)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].action").value("REFERRAL_RESUBMITTED"))
                .andExpect(jsonPath("$.items[0].correlationId").value(correlation));
        search("", auditor).andExpect(status().isBadRequest());
        search("resourceId=a&correlationId=b", auditor).andExpect(status().isBadRequest());
        search("resourceId=not%20an%20id", auditor).andExpect(status().isBadRequest());
    }

    private void append(String resourceId, String action, String role, Instant at, String correlationId) {
        records.append(new AuditRecord(UUID.randomUUID(), "ms03", action, "referral", resourceId,
                "sub-" + role.toLowerCase(), role, at, correlationId));
    }

    private ResultActions search(String query, String token) throws Exception {
        return mockMvc.perform(get("/api/v1/audit?" + query).header("Authorization", "Bearer " + token));
    }
}
