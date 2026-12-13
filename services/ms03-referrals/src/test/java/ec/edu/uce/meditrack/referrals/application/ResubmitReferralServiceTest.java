package ec.edu.uce.meditrack.referrals.application;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.CENTER_A;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.HOSPITAL_B;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.HOSPITAL_C;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.ID;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.ORIGIN_COORDINATOR;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.T0;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.returned;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.submitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException;
import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.DestinationNotAvailableException;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.InvalidTransitionException;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.in.ResubmitReferralCommand;
import ec.edu.uce.meditrack.referrals.ports.out.CatalogFacility;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogUnavailableException;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEventType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.StoredReferral;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Sending a returned referral again, with the catalog, the store and the outbox as fakes. */
class ResubmitReferralServiceTest {

    private static final long LOCK_VERSION = 4;
    private static final Actor COLLEAGUE =
            new Actor("sub-colleague", ActorRole.ORIGINATING_PHYSICIAN, CENTER_A);
    private static final ResubmitReferralCommand NO_CHANGES =
            new ResubmitReferralCommand(null, null, null);

    private final Map<FacilityId, CatalogFacility> catalog = new HashMap<>();
    private final List<FacilityId> catalogCalls = new ArrayList<>();
    private final List<Referral> updates = new ArrayList<>();
    private final List<Long> lockVersionsGiven = new ArrayList<>();
    private final List<ReferralEvent> events = new ArrayList<>();
    private boolean catalogDown;
    private Referral inStore;
    private ResubmitReferralService service;

    @BeforeEach
    void setUp() {
        catalog.put(CENTER_A, new CatalogFacility(CENTER_A, "network-north", true, true));
        catalog.put(HOSPITAL_B, new CatalogFacility(HOSPITAL_B, "network-north", true, true));
        catalog.put(HOSPITAL_C, new CatalogFacility(HOSPITAL_C, "network-south", true, true));
        inStore = returned();

        FacilityCatalogPort catalogPort = id -> {
            catalogCalls.add(id);
            if (catalogDown) {
                throw new FacilityCatalogUnavailableException("down", new RuntimeException());
            }
            return Optional.ofNullable(catalog.get(id));
        };
        ReferralRepository repository = new ReferralRepository() {
            @Override
            public void add(Referral referral) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<StoredReferral> findById(UUID id) {
                return id.equals(inStore.id())
                        ? Optional.of(new StoredReferral(inStore, LOCK_VERSION)) : Optional.empty();
            }

            @Override
            public void update(Referral changed, long readLockVersion) {
                updates.add(changed);
                lockVersionsGiven.add(readLockVersion);
            }
        };
        service = new ResubmitReferralService(repository, catalogPort, events::add, Supplier::get,
                Clock.fixed(T0.plusSeconds(600), ZoneOffset.UTC), UUID::randomUUID);
    }

    @Test
    void aColleagueOfTheOriginResubmitsAndTheVersionGrowsKeepingTheHistory() {
        int entriesBefore = inStore.history().size();

        Referral again = service.resubmit(COLLEAGUE, ID, NO_CHANGES, "corr-1");

        assertThat(again.status()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(again.version()).isEqualTo(2);
        assertThat(again.history()).hasSize(entriesBefore + 1);
        assertThat(again.history().subList(0, entriesBefore)).isEqualTo(inStore.history());
        assertThat(again.history().get(entriesBefore).action()).isEqualTo(HistoryAction.RESUBMITTED);
        assertThat(again.receiptDeadline()).isEqualTo(T0.plusSeconds(600).plus(Referral.RECEIPT_WINDOW));
        assertThat(updates).containsExactly(again);
        assertThat(lockVersionsGiven).containsExactly(LOCK_VERSION);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).type()).isEqualTo(ReferralEventType.RESUBMITTED);
        assertThat(events.get(0).actor()).isEqualTo(COLLEAGUE);
        assertThat(events.get(0).correlationId()).isEqualTo("corr-1");
    }

    @Test
    void whatIsNotSentKeepsItsValueAndWhatIsSentChanges() {
        Referral again = service.resubmit(COLLEAGUE, ID,
                new ResubmitReferralCommand(null, null, "  Fracture confirmed by x-ray  "), "corr-1");

        assertThat(again.summary()).isEqualTo("Fracture confirmed by x-ray");
        assertThat(again.destinationFacilityId()).isEqualTo(HOSPITAL_B);
        assertThat(again.referralType()).isEqualTo(ReferralType.INTERNAL);
    }

    @Test
    void anotherDestinationOutsideTheNetworkBecomesExternalAndNeedsItsCode() {
        ResubmitReferralCommand toHospitalC =
                new ResubmitReferralCommand("hospital-c", "AUTH-2026-0042", null);

        Referral again = service.resubmit(COLLEAGUE, ID, toHospitalC, "corr-1");

        assertThat(again.destinationFacilityId()).isEqualTo(HOSPITAL_C);
        assertThat(again.referralType()).isEqualTo(ReferralType.EXTERNAL);

        assertThatThrownBy(() -> service.resubmit(COLLEAGUE, ID,
                new ResubmitReferralCommand("hospital-c", null, null), "corr-2"))
                .isInstanceOf(InvalidReferralException.class);
        assertThat(updates).hasSize(1);
        assertThat(events).hasSize(1);
    }

    @Test
    void aDestinationThatCannotReceiveAnymoreStoresNothing() {
        catalog.put(HOSPITAL_B, new CatalogFacility(HOSPITAL_B, "network-north", false, true));

        assertThatThrownBy(() -> service.resubmit(COLLEAGUE, ID, NO_CHANGES, "corr-1"))
                .isInstanceOf(DestinationNotAvailableException.class);

        assertThat(updates).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void whenTheCatalogDoesNotAnswerNothingIsStored() {
        catalogDown = true;

        assertThatThrownBy(() -> service.resubmit(COLLEAGUE, ID, NO_CHANGES, "corr-1"))
                .isInstanceOf(FacilityCatalogUnavailableException.class);

        assertThat(updates).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void whoMayNotResubmitOrWrongStatusIsRefusedWithoutAskingTheCatalog() {
        Actor otherFacility = new Actor("sub-other", ActorRole.ORIGINATING_PHYSICIAN, HOSPITAL_C);
        assertThatThrownBy(() -> service.resubmit(otherFacility, ID, NO_CHANGES, "c-1"))
                .as("physician of another facility").isInstanceOf(ActionNotAllowedException.class);
        assertThatThrownBy(() -> service.resubmit(ORIGIN_COORDINATOR, ID, NO_CHANGES, "c-1"))
                .as("a coordinator is not a physician").isInstanceOf(ActionNotAllowedException.class);

        inStore = submitted();
        assertThatThrownBy(() -> service.resubmit(COLLEAGUE, ID, NO_CHANGES, "c-1"))
                .as("only a RETURNED referral").isInstanceOf(InvalidTransitionException.class);

        assertThat(catalogCalls).isEmpty();
        assertThat(updates).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void aReferralThatDoesNotExistIsNotFound() {
        assertThatThrownBy(() -> service.resubmit(COLLEAGUE, UUID.randomUUID(), NO_CHANGES, "c-1"))
                .isInstanceOf(ReferralNotFoundException.class);
    }
}
