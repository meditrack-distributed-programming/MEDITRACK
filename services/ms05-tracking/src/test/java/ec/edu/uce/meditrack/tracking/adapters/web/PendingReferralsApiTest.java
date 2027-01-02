package ec.edu.uce.meditrack.tracking.adapters.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.tracking.TestTokens;
import ec.edu.uce.meditrack.tracking.TestcontainersConfiguration;
import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.time.Duration;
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

/**
 * The list of the receiving coordinators (SRS FR-028) with a real PostgreSQL: which referrals each
 * one sees, in which order, and who may not read it. The deadlines are the default 72 hours.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class PendingReferralsApiTest {

    private static final TestTokens TOKENS = new TestTokens();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ReferralTrackingStore tracking;

    @DynamicPropertySource
    static void useTheTestRealm(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheTestRealm() {
        TOKENS.stop();
    }

    @Test
    void aCoordinatorSeesOnlyTheReferralsThatWaitForTheirFacility() throws Exception {
        String hospital = hospital();
        UUID toReceive = keep(Stage.SUBMITTED, hours(1), hospital);
        UUID toReview = keep(Stage.RECEIVED, hours(2), hospital);
        // Already accepted: nothing left to do for the destination
        keep(Stage.ACCEPTED, hours(3), hospital);
        // Waits for another hospital
        keep(Stage.SUBMITTED, hours(4), hospital());

        pending(TOKENS.staff("RECEIVING_COORDINATOR", hospital))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].referralId").value(toReview.toString()))
                .andExpect(jsonPath("$.items[0].stage").value("RECEIVED"))
                .andExpect(jsonPath("$.items[1].referralId").value(toReceive.toString()))
                .andExpect(jsonPath("$.items[1].originFacilityId").value("hosp-origin"))
                // Ids and times only: the view keeps no patient data
                .andExpect(jsonPath("$.items[0].patientId").doesNotExist())
                .andExpect(jsonPath("$.items[0].physicianSubject").doesNotExist());
    }

    @Test
    void anOverdueReferralIsMarkedAndListedFirst() throws Exception {
        String hospital = hospital();
        UUID inTime = keep(Stage.SUBMITTED, hours(1), hospital);
        // 100 hours without a receipt, the limit is 72
        UUID overdue = keep(Stage.SUBMITTED, hours(100), hospital);

        pending(TOKENS.staff("RECEIVING_COORDINATOR", hospital))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].referralId").value(overdue.toString()))
                .andExpect(jsonPath("$.items[0].overdue").value(true))
                .andExpect(jsonPath("$.items[0].elapsedHours").value(100))
                .andExpect(jsonPath("$.items[1].referralId").value(inTime.toString()))
                .andExpect(jsonPath("$.items[1].overdue").value(false))
                .andExpect(jsonPath("$.items[1].elapsedHours").value(1));
    }

    @Test
    void onlyAReceivingCoordinatorWithAFacilityMayReadTheList() throws Exception {
        pending(TOKENS.staff("ORIGINATING_PHYSICIAN", "hosp-b")).andExpect(status().isForbidden());
        pending(TOKENS.staff("ORIGINATING_COORDINATOR", "hosp-b")).andExpect(status().isForbidden());
        pending(TOKENS.staff("AUDITOR", null)).andExpect(status().isForbidden());
        // The facility comes only from the token: without it there is no list
        pending(TOKENS.staff("RECEIVING_COORDINATOR", null)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/tracking/pending")).andExpect(status().isUnauthorized());
    }

    private UUID keep(Stage stage, Instant waitingSince, String destination) {
        UUID id = UUID.randomUUID();
        tracking.save(new TrackedReferral(id, 1, stage, waitingSince, "hosp-origin", destination, "sub-p1",
                UUID.randomUUID(), "test"));
        return id;
    }

    /** A facility of its own for each test, so the rows of one test never show up in another. */
    private static String hospital() {
        return "hosp-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** A moment some hours ago, plus a few minutes so the whole hours are stable during the test. */
    private static Instant hours(long ago) {
        return Instant.now().minus(Duration.ofHours(ago)).minus(Duration.ofMinutes(5));
    }

    private ResultActions pending(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/tracking/pending").header("Authorization", "Bearer " + token));
    }
}
