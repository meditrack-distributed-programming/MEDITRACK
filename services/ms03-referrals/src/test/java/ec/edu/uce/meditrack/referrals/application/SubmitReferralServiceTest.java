package ec.edu.uce.meditrack.referrals.application;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.CENTER_A;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.HOSPITAL_B;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.ORIGIN_COORDINATOR;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.PHYSICIAN;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException;
import ec.edu.uce.meditrack.referrals.domain.DestinationNotAvailableException;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.in.SubmitReferralCommand;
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

/** The rules of sending a referral, with the catalog, the store and the outbox replaced by fakes. */
class SubmitReferralServiceTest {

    private static final FacilityId HOSPITAL_C = new FacilityId("hospital-c");

    private final Map<FacilityId, CatalogFacility> catalog = new HashMap<>();
    private final List<FacilityId> catalogCalls = new ArrayList<>();
    private final List<Referral> stored = new ArrayList<>();
    private final List<ReferralEvent> events = new ArrayList<>();
    private boolean catalogDown;
    private SubmitReferralService service;

    @BeforeEach
    void setUp() {
        catalog.put(CENTER_A, new CatalogFacility(CENTER_A, "network-north", true, true));
        catalog.put(HOSPITAL_B, new CatalogFacility(HOSPITAL_B, "network-north", true, true));
        catalog.put(HOSPITAL_C, new CatalogFacility(HOSPITAL_C, "network-south", true, true));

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
                stored.add(referral);
            }

            @Override
            public Optional<StoredReferral> findById(UUID id) {
                return Optional.empty();
            }

            @Override
            public void update(Referral changed, long readLockVersion) {
                throw new UnsupportedOperationException();
            }
        };
        Supplier<UUID> ids = UUID::randomUUID;
        service = new SubmitReferralService(repository, catalogPort, events::add, Supplier::get,
                Clock.fixed(T0, ZoneOffset.UTC), ids);
    }

    private static SubmitReferralCommand command(String destination, String code) {
        return new SubmitReferralCommand("PAT-SYN-0001", destination, code, "Suspected fracture");
    }

    @Test
    void sendsAReferralInsideTheNetworkAsInternal() {
        Referral referral = service.submit(PHYSICIAN, command("hospital-b", null), "corr-1");

        assertThat(referral.status()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(referral.version()).isEqualTo(1);
        assertThat(referral.referralType()).isEqualTo(ReferralType.INTERNAL);
        assertThat(referral.originFacilityId()).isEqualTo(CENTER_A);
        assertThat(referral.submittedAt()).isEqualTo(T0);
        assertThat(stored).containsExactly(referral);
    }

    @Test
    void recordsTheEventOfTheSubmissionWithTheCorrelationId() {
        Referral referral = service.submit(PHYSICIAN, command("hospital-b", null), "corr-1");

        assertThat(events).hasSize(1);
        ReferralEvent event = events.get(0);
        assertThat(event.type()).isEqualTo(ReferralEventType.SUBMITTED);
        assertThat(event.referral()).isEqualTo(referral);
        assertThat(event.actor()).isEqualTo(PHYSICIAN);
        assertThat(event.correlationId()).isEqualTo("corr-1");
        assertThat(event.eventId()).isNotEqualTo(referral.id());
    }

    @Test
    void sendsAReferralOutsideTheNetworkAsExternalWithItsCode() {
        Referral referral = service.submit(PHYSICIAN, command("hospital-c", "AUTH-2026-0042"), "c-1");

        assertThat(referral.referralType()).isEqualTo(ReferralType.EXTERNAL);
        assertThat(referral.authorization()).isPresent();
    }

    @Test
    void anExternalReferralWithoutCodeStoresNothing() {
        assertThatThrownBy(() -> service.submit(PHYSICIAN, command("hospital-c", null), "c-1"))
                .isInstanceOf(InvalidReferralException.class);

        assertThat(stored).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void refusesADestinationEqualToTheOriginWithoutAskingTheCatalog() {
        assertThatThrownBy(() -> service.submit(PHYSICIAN, command("center-a", null), "c-1"))
                .isInstanceOf(InvalidReferralException.class);

        assertThat(catalogCalls).isEmpty();
        assertThat(stored).isEmpty();
    }

    @Test
    void refusesADestinationThatCannotReceiveAndStoresNothing() {
        catalog.put(HOSPITAL_B, new CatalogFacility(HOSPITAL_B, "network-north", false, true));
        assertThatThrownBy(() -> service.submit(PHYSICIAN, command("hospital-b", null), "c-1"))
                .as("inactive").isInstanceOf(DestinationNotAvailableException.class);

        catalog.put(HOSPITAL_B, new CatalogFacility(HOSPITAL_B, "network-north", true, false));
        assertThatThrownBy(() -> service.submit(PHYSICIAN, command("hospital-b", null), "c-1"))
                .as("no traumatology").isInstanceOf(DestinationNotAvailableException.class);

        assertThatThrownBy(() -> service.submit(PHYSICIAN, command("hospital-z", null), "c-1"))
                .as("unknown").isInstanceOf(DestinationNotAvailableException.class);

        assertThat(stored).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void whenTheCatalogDoesNotAnswerNothingIsStored() {
        catalogDown = true;

        assertThatThrownBy(() -> service.submit(PHYSICIAN, command("hospital-b", null), "c-1"))
                .isInstanceOf(FacilityCatalogUnavailableException.class);

        assertThat(stored).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void onlyAPhysicianSendsAndTheCatalogIsNotAsked() {
        assertThatThrownBy(() -> service.submit(ORIGIN_COORDINATOR, command("hospital-b", null), "c-1"))
                .isInstanceOf(ActionNotAllowedException.class);

        assertThat(catalogCalls).isEmpty();
        assertThat(stored).isEmpty();
    }

    @Test
    void aWrongPatientIdIsRefusedBeforeAskingTheCatalog() {
        SubmitReferralCommand wrong =
                new SubmitReferralCommand("1234", "hospital-b", null, "Suspected fracture");

        assertThatThrownBy(() -> service.submit(PHYSICIAN, wrong, "c-1"))
                .isInstanceOf(InvalidReferralException.class);

        assertThat(catalogCalls).isEmpty();
    }
}
