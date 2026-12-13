package ec.edu.uce.meditrack.referrals.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the use case decides on top of the store: what a patient does not read and what is refused. */
class ReferralQueriesTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final UUID ID = UUID.randomUUID();
    private static final ReferralView REFERRAL = new ReferralView(ID, "PAT-AAA-0001", "center-a", "hospital-b",
            ReferralType.INTERNAL, null, "Fracture of the tibia", ReferralStatus.RETURNED, 1, "sub-p1", NOW, NOW, NOW);
    private static final HistoryEntry RETURNED = new HistoryEntry(HistoryAction.RETURNED, ReferralStatus.RECEIVED,
            ReferralStatus.RETURNED, 1, "sub-receiver", ActorRole.RECEIVING_COORDINATOR,
            new FacilityId("hospital-b"), "The patient id is wrong", NOW);

    /** A store that always has the same referral, so the test sees only what the use case adds. */
    private final ReferralReadStore store = new ReferralReadStore() {
        @Override
        public ReferralPage search(Viewer viewer, ReferralSearch search) {
            return new ReferralPage(List.of(REFERRAL), search.page(), search.size(), 1);
        }

        @Override
        public Optional<ReferralDetailView> findById(Viewer viewer, UUID id) {
            return id.equals(ID) ? Optional.of(new ReferralDetailView(REFERRAL, List.of(RETURNED))) : Optional.empty();
        }
    };
    private final ReferralQueries queries = new ReferralQueries(store);

    @Test
    void aPatientNeverReadsTheSummaryNorTheReasonsButStaffDoes() {
        Viewer patient = new Viewer(Viewer.Role.PATIENT, "PAT-AAA-0001");
        Viewer physician = new Viewer(Viewer.Role.ORIGINATING_PHYSICIAN, "sub-p1");

        ReferralDetailView forThePatient = queries.get(patient, ID);
        ReferralDetailView forTheStaff = queries.get(physician, ID);

        assertThat(forThePatient.referral().summary()).isNull();
        assertThat(forThePatient.history().get(0).reason()).isNull();
        assertThat(queries.list(patient, null, 0, 20).items().get(0).summary()).isNull();
        assertThat(forTheStaff.referral().summary()).isEqualTo("Fracture of the tibia");
        assertThat(forTheStaff.history().get(0).reason()).isEqualTo("The patient id is wrong");
    }

    @Test
    void aReferralTheStoreDoesNotReturnDoesNotExistForTheCaller() {
        Viewer viewer = new Viewer(Viewer.Role.ORIGINATING_PHYSICIAN, "sub-p2");

        assertThatThrownBy(() -> queries.get(viewer, UUID.randomUUID()))
                .isInstanceOf(ReferralNotFoundException.class);
    }

    @Test
    void aRequestThatCouldHarmTheSearchIsRefusedBeforeItReachesTheStore() {
        assertThatThrownBy(() -> new ReferralSearch("x".repeat(101), null, null, null, null, 0, 20))
                .isInstanceOf(InvalidReferralException.class);
        assertThatThrownBy(() -> ReferralSearch.listing(null, 0, 101)).isInstanceOf(InvalidReferralException.class);
        assertThatThrownBy(() -> ReferralSearch.listing(null, -1, 20)).isInstanceOf(InvalidReferralException.class);
        assertThatThrownBy(() -> ReferralSearch.listing(null, 500, 20)).isInstanceOf(InvalidReferralException.class);
        assertThatThrownBy(() -> new ReferralSearch(null, null, null, NOW, NOW, 0, 20))
                .isInstanceOf(InvalidReferralException.class);
    }
}
