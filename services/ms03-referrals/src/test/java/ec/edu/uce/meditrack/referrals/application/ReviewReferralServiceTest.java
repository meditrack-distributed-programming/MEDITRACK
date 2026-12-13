package ec.edu.uce.meditrack.referrals.application;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.HOSPITAL_C;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.ID;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.ORIGIN_COORDINATOR;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.RECEIVER;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.T0;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.accepted;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.received;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.submitted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.domain.ActionNotAllowedException;
import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.InvalidTransitionException;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEventType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.StoredReferral;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the destination does with a referral: receive, accept and return, with fakes for the ports. */
class ReviewReferralServiceTest {

    private static final long LOCK_VERSION = 7;

    private final List<Referral> updates = new ArrayList<>();
    private final List<Long> lockVersionsGiven = new ArrayList<>();
    private final List<ReferralEvent> events = new ArrayList<>();
    private Referral inStore;
    private ReviewReferralService service;

    @BeforeEach
    void setUp() {
        inStore = submitted();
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
                inStore = changed;
            }
        };
        service = new ReviewReferralService(repository, events::add, Supplier::get,
                Clock.fixed(T0.plusSeconds(60), ZoneOffset.UTC), UUID::randomUUID);
    }

    @Test
    void receivesAndThenAcceptsAndEachStepIsStoredWithItsEvent() {
        Referral receivedOne = service.receive(RECEIVER, ID, "corr-1");
        Referral acceptedOne = service.accept(RECEIVER, ID, "corr-2");

        assertThat(receivedOne.status()).isEqualTo(ReferralStatus.RECEIVED);
        assertThat(acceptedOne.status()).isEqualTo(ReferralStatus.ACCEPTED);
        assertThat(updates).containsExactly(receivedOne, acceptedOne);
        // The store is told which version was read, so it can refuse a concurrent change
        assertThat(lockVersionsGiven).containsOnly(LOCK_VERSION);
        assertThat(events).extracting(ReferralEvent::type)
                .containsExactly(ReferralEventType.RECEIVED, ReferralEventType.ACCEPTED);
        assertThat(events).extracting(ReferralEvent::correlationId).containsExactly("corr-1", "corr-2");
        assertThat(events.get(0).actor()).isEqualTo(RECEIVER);
    }

    @Test
    void returnsAReferralWithItsReasonInTheEvent() {
        inStore = received();

        Referral returned = service.returnForCorrection(
                RECEIVER, ID, "  The authorization code is missing the year  ", "corr-1");

        assertThat(returned.status()).isEqualTo(ReferralStatus.RETURNED);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).type()).isEqualTo(ReferralEventType.RETURNED);
        assertThat(events.get(0).reason()).isEqualTo("The authorization code is missing the year");
    }

    @Test
    void returningWithoutAReasonStoresNothing() {
        inStore = received();

        assertThatThrownBy(() -> service.returnForCorrection(RECEIVER, ID, "  ", "corr-1"))
                .isInstanceOf(InvalidReferralException.class);

        assertThat(updates).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void aCoordinatorOfAnotherFacilityIsForbiddenAndNothingChanges() {
        Actor stranger = new Actor("sub-stranger", ActorRole.RECEIVING_COORDINATOR, HOSPITAL_C);

        assertThatThrownBy(() -> service.receive(stranger, ID, "corr-1"))
                .isInstanceOf(ActionNotAllowedException.class);

        assertThat(updates).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void anActionInTheWrongStatusIsAConflictAndNothingChanges() {
        // Accepting needs RECEIVED and the referral is still SUBMITTED
        assertThatThrownBy(() -> service.accept(RECEIVER, ID, "corr-1"))
                .isInstanceOf(InvalidTransitionException.class);

        assertThat(updates).isEmpty();
        assertThat(events).isEmpty();
    }

    @Test
    void aReferralThatDoesNotExistIsNotFound() {
        assertThatThrownBy(() -> service.receive(RECEIVER, UUID.randomUUID(), "corr-1"))
                .isInstanceOf(ReferralNotFoundException.class);

        assertThat(events).isEmpty();
    }

    @Test
    void theCoordinatorOfTheOriginClosesAnAcceptedReferral() {
        inStore = accepted();

        Referral closed = service.close(ORIGIN_COORDINATOR, ID, "corr-1");

        assertThat(closed.status()).isEqualTo(ReferralStatus.CLOSED);
        assertThat(updates).containsExactly(closed);
        assertThat(events).extracting(ReferralEvent::type).containsExactly(ReferralEventType.CLOSED);
        assertThat(events.get(0).actor()).isEqualTo(ORIGIN_COORDINATOR);
    }

    @Test
    void closingBeforeTheAcceptanceOrByTheReceiverStoresNothing() {
        // Still SUBMITTED: the origin cannot close yet
        assertThatThrownBy(() -> service.close(ORIGIN_COORDINATOR, ID, "corr-1"))
                .isInstanceOf(InvalidTransitionException.class);

        inStore = accepted();
        assertThatThrownBy(() -> service.close(RECEIVER, ID, "corr-2"))
                .isInstanceOf(ActionNotAllowedException.class);

        assertThat(updates).isEmpty();
        assertThat(events).isEmpty();
    }
}
