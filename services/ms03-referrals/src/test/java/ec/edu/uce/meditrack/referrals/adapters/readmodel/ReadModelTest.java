package ec.edu.uce.meditrack.referrals.adapters.readmodel;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.referrals.TestContainers;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.query.ReferralDetailView;
import ec.edu.uce.meditrack.referrals.query.ReferralPage;
import ec.edu.uce.meditrack.referrals.query.ReferralSearch;
import ec.edu.uce.meditrack.referrals.query.ReferralView;
import ec.edu.uce.meditrack.referrals.query.Viewer;
import ec.edu.uce.meditrack.referrals.resilience.CircuitBreakerSettings;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The read model against a real OpenSearch in Docker: what is written, what each role may read, and
 * what a text search can and cannot do. Each test has its own alias, so the data of one never reaches
 * another.
 */
@Tag("functional")
class ReadModelTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private ReadModelIndexes indexes;
    private OpenSearchReferralReadStore store;
    private ReferralEventParser parser;

    @BeforeEach
    void startWithAnEmptyReadModel() {
        JsonMapper json = JsonMapper.builder().build();
        ReadModelProperties properties = new ReadModelProperties(
                TestContainers.openSearchUrl(), "t" + UUID.randomUUID().toString().replace("-", ""), "",
                "unused", "unused", false, Duration.ofSeconds(5), Duration.ofSeconds(30),
                new CircuitBreakerSettings(10, 50, Duration.ofSeconds(30), 3, Duration.ofSeconds(2)));
        OpenSearchHttp http = new OpenSearchHttp(properties, json);
        indexes = new ReadModelIndexes(http, json, properties.alias());
        store = new OpenSearchReferralReadStore(http, indexes);
        parser = new ReferralEventParser(json);
        indexes.ensureAlias();
    }

    // --- writing

    @Test
    void theSameEventTwiceAndAnOlderEventAfterANewerOneChangeNothingInTheState() {
        SampleReferral referral = SampleReferral.of("PAT-AAA-0001", "center-a", "hospital-b", "sub-p1", "Fracture");
        UUID submittedId = UUID.randomUUID();

        write(referral.submitted(submittedId, T0));
        write(referral.received(T0.plusSeconds(60)));
        // Kafka delivers at least once: the first event comes again, after the second one
        write(referral.submitted(submittedId, T0));

        ReferralDetailView detail = store.findById(physician("sub-p1"), referral.id()).orElseThrow();
        assertThat(detail.referral().status()).isEqualTo(ReferralStatus.RECEIVED);
        assertThat(detail.referral().updatedAt()).isEqualTo(T0.plusSeconds(60));
        assertThat(detail.history()).extracting(entry -> entry.action())
                .containsExactly(HistoryAction.SUBMITTED, HistoryAction.RECEIVED);
        assertThat(detail.history().get(1).fromStatus()).isEqualTo(ReferralStatus.SUBMITTED);
    }

    @Test
    void anEventThatArrivesLateStillJoinsTheTimelineButDoesNotMoveTheStateBack() {
        SampleReferral referral = SampleReferral.of("PAT-AAA-0001", "center-a", "hospital-b", "sub-p1", "Fracture");

        write(referral.received(T0.plusSeconds(60)));
        write(referral.submitted(T0));

        ReferralDetailView detail = store.findById(physician("sub-p1"), referral.id()).orElseThrow();
        assertThat(detail.referral().status()).isEqualTo(ReferralStatus.RECEIVED);
        assertThat(detail.history()).extracting(entry -> entry.action())
                .containsExactly(HistoryAction.SUBMITTED, HistoryAction.RECEIVED);
    }

    // --- reading

    @Test
    void eachRoleSeesOnlyTheReferralsOfItsScopeAndOtherReferralsDoNotExistForIt() {
        SampleReferral mine = SampleReferral.of("PAT-AAA-0001", "center-a", "hospital-b", "sub-p1", "Fracture of the tibia");
        SampleReferral other = SampleReferral.of("PAT-BBB-0002", "center-c", "hospital-b", "sub-p2", "Dislocated shoulder");
        write(mine.submitted(T0));
        write(other.submitted(T0.plusSeconds(10)));

        assertThat(idsOf(physician("sub-p1"))).containsExactly(mine.id());
        assertThat(idsOf(physician("sub-p3"))).isEmpty();
        assertThat(idsOf(viewer(Viewer.Role.ORIGINATING_COORDINATOR, "center-a"))).containsExactly(mine.id());
        assertThat(idsOf(viewer(Viewer.Role.ORIGINATING_COORDINATOR, "center-z"))).isEmpty();
        assertThat(idsOf(viewer(Viewer.Role.RECEIVING_COORDINATOR, "hospital-b")))
                .containsExactly(other.id(), mine.id());
        assertThat(idsOf(viewer(Viewer.Role.RECEIVING_COORDINATOR, "center-a"))).isEmpty();
        assertThat(idsOf(patient("PAT-BBB-0002"))).containsExactly(other.id());
        assertThat(idsOf(patient("PAT-ZZZ-0009"))).isEmpty();

        // The same rule for one referral: outside the scope there is nothing to read
        assertThat(store.findById(physician("sub-p1"), mine.id())).isPresent();
        assertThat(store.findById(physician("sub-p1"), other.id())).isEmpty();
        assertThat(store.findById(patient("PAT-AAA-0001"), other.id())).isEmpty();
    }

    @Test
    void theListIsPagedNewestChangeFirstAndCanBeFilteredByStatus() {
        List<SampleReferral> referrals = java.util.stream.IntStream.range(0, 5)
                .mapToObj(i -> SampleReferral.of("PAT-AAA-000" + i, "center-a", "hospital-b", "sub-p1", "Case " + i))
                .toList();
        for (int i = 0; i < 5; i++) {
            write(referrals.get(i).submitted(T0.plusSeconds(i * 10L)));
        }
        write(referrals.get(0).received(T0.plusSeconds(100)));
        write(referrals.get(1).received(T0.plusSeconds(110)));

        ReferralPage first = store.search(physician("sub-p1"), ReferralSearch.listing(null, 0, 2));
        ReferralPage second = store.search(physician("sub-p1"), ReferralSearch.listing(null, 1, 2));
        ReferralPage last = store.search(physician("sub-p1"), ReferralSearch.listing(null, 2, 2));
        ReferralPage received = store.search(physician("sub-p1"), ReferralSearch.listing(ReferralStatus.RECEIVED, 0, 10));

        assertThat(first.totalItems()).isEqualTo(5);
        assertThat(first.items()).extracting(ReferralView::id)
                .containsExactly(referrals.get(1).id(), referrals.get(0).id());
        assertThat(second.items()).extracting(ReferralView::id)
                .containsExactly(referrals.get(4).id(), referrals.get(3).id());
        assertThat(last.items()).extracting(ReferralView::id).containsExactly(referrals.get(2).id());
        assertThat(received.totalItems()).isEqualTo(2);
    }

    @Test
    void theTextIsPlainAndOnlyNarrowsWhatTheRoleAlreadySees() {
        SampleReferral first = SampleReferral.of("PAT-AAA-0001", "center-a", "hospital-b", "sub-p1", "Fracture of the left tibia");
        SampleReferral second = SampleReferral.of("PAT-BBB-0002", "center-c", "hospital-b", "sub-p2", "Dislocated shoulder");
        write(first.submitted(T0));
        write(second.submitted(T0.plusSeconds(3600)));
        Viewer receiver = viewer(Viewer.Role.RECEIVING_COORDINATOR, "hospital-b");

        // Ids ignore the case; the summary is searched by words (staff only)
        assertThat(idsOf(receiver, search("pat-aaa-0001"))).containsExactly(first.id());
        assertThat(idsOf(receiver, search("fracture"))).containsExactly(first.id());
        assertThat(idsOf(patient("PAT-AAA-0001"), search("fracture"))).isEmpty();
        // Text that looks like a query language is only text: nothing matches and nothing breaks
        assertThat(idsOf(receiver, search("status:SUBMITTED OR *"))).isEmpty();
        assertThat(idsOf(receiver, search("*"))).isEmpty();
        // Text can never show what the role does not see
        assertThat(idsOf(viewer(Viewer.Role.RECEIVING_COORDINATOR, "hospital-x"), search("fracture"))).isEmpty();

        // The filters of facility and of moment of the last change
        assertThat(idsOf(receiver, new ReferralSearch(null, null, new FacilityId("center-c"), null, null, 0, 20)))
                .containsExactly(second.id());
        assertThat(idsOf(receiver, new ReferralSearch(null, null, null, T0.plusSeconds(1800), null, 0, 20)))
                .containsExactly(second.id());
        assertThat(idsOf(receiver, new ReferralSearch(null, null, null, null, T0.plusSeconds(1800), 0, 20)))
                .containsExactly(first.id());
    }

    // --- helpers

    private void write(String message) {
        store.apply(parser.parse(message).orElseThrow());
        // A search sees a write after a refresh; OpenSearch does it by itself every second
        indexes.refresh();
    }

    private List<UUID> idsOf(Viewer viewer) {
        return idsOf(viewer, ReferralSearch.listing(null, 0, 50));
    }

    private List<UUID> idsOf(Viewer viewer, ReferralSearch search) {
        return store.search(viewer, search).items().stream().map(ReferralView::id).toList();
    }

    private static ReferralSearch search(String text) {
        return new ReferralSearch(text, null, null, null, null, 0, 20);
    }

    private static Viewer physician(String subject) {
        return viewer(Viewer.Role.ORIGINATING_PHYSICIAN, subject);
    }

    private static Viewer patient(String patientId) {
        return viewer(Viewer.Role.PATIENT, patientId);
    }

    private static Viewer viewer(Viewer.Role role, String scope) {
        return new Viewer(role, scope);
    }
}
