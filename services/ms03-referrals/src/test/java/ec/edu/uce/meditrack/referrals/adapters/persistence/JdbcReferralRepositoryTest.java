package ec.edu.uce.meditrack.referrals.adapters.persistence;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.CENTER_A;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.CODE;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.HOSPITAL_B;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.ORIGIN_COORDINATOR;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.PATIENT;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.PHYSICIAN;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.RECEIVER;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.ActorRole;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralConflictException;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.StoredReferral;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * The repository stores a referral and its history, gives them back unchanged, and refuses a save
 * when somebody else saved first. It runs against a real PostgreSQL.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class JdbcReferralRepositoryTest {

    private static final Actor COLLEAGUE =
            new Actor("sub-colleague", ActorRole.ORIGINATING_PHYSICIAN, CENTER_A);

    @Autowired
    private ReferralRepository repository;

    @Test
    void storesAReferralAndGivesItBackWithItsHistory() {
        Referral referral = submitted();

        repository.add(referral);

        StoredReferral stored = repository.findById(referral.id()).orElseThrow();
        assertThat(stored.referral()).isEqualTo(referral);
        assertThat(stored.lockVersion()).isZero();
    }

    @Test
    void storesAnExternalReferralWithItsAuthorizationCode() {
        Referral referral = Referral.submit(UUID.randomUUID(), PHYSICIAN, PATIENT, HOSPITAL_B,
                ReferralType.EXTERNAL, CODE, "Needs an orthopaedic surgeon", T0);

        repository.add(referral);

        assertThat(repository.findById(referral.id()).orElseThrow().referral()).isEqualTo(referral);
    }

    @Test
    void anUnknownReferralIsNotFound() {
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void followsAReferralFromSubmissionToClosing() {
        Referral referral = submitted();
        repository.add(referral);

        Referral received = save(referral.id(), r -> r.receive(RECEIVER, T0.plusSeconds(60)));
        Referral accepted = save(referral.id(), r -> r.accept(RECEIVER, T0.plusSeconds(120)));
        Referral closed = save(referral.id(), r -> r.close(ORIGIN_COORDINATOR, T0.plusSeconds(180)));

        StoredReferral stored = repository.findById(referral.id()).orElseThrow();
        assertThat(stored.referral()).isEqualTo(closed);
        assertThat(stored.referral().status()).isEqualTo(ReferralStatus.CLOSED);
        assertThat(stored.referral().history()).extracting(entry -> entry.action())
                .containsExactly(HistoryAction.SUBMITTED, HistoryAction.RECEIVED,
                        HistoryAction.ACCEPTED, HistoryAction.CLOSED);
        // Three saves after the insert
        assertThat(stored.lockVersion()).isEqualTo(3);
        assertThat(received.history()).hasSize(2);
        assertThat(accepted.history()).hasSize(3);
    }

    @Test
    void aResubmissionByAColleagueKeepsTheFirstPhysicianAndEveryEarlierEntry() {
        Referral referral = submitted();
        repository.add(referral);
        save(referral.id(), r -> r.receive(RECEIVER, T0.plusSeconds(60)));
        save(referral.id(), r -> r.returnForCorrection(RECEIVER, "The summary is vague", T0.plusSeconds(120)));

        save(referral.id(), r -> r.resubmit(COLLEAGUE, null, ReferralType.INTERNAL, null,
                "Suspected fracture of the left tibia, X-ray attached", T0.plusSeconds(3600)));

        Referral stored = repository.findById(referral.id()).orElseThrow().referral();
        assertThat(stored.version()).isEqualTo(2);
        assertThat(stored.status()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(stored.physicianSubject()).isEqualTo(PHYSICIAN.subject());
        assertThat(stored.submittedAt()).isEqualTo(T0.plusSeconds(3600));
        assertThat(stored.history()).extracting(entry -> entry.action())
                .containsExactly(HistoryAction.SUBMITTED, HistoryAction.RECEIVED,
                        HistoryAction.RETURNED, HistoryAction.RESUBMITTED);
        assertThat(stored.history().get(2).reason()).isEqualTo("The summary is vague");
        assertThat(stored.history().get(3).actorSubject()).isEqualTo(COLLEAGUE.subject());
    }

    @Test
    void refusesToStoreTheSameReferralTwice() {
        Referral referral = submitted();
        repository.add(referral);

        assertThatThrownBy(() -> repository.add(referral))
                .isInstanceOf(ReferralConflictException.class);
    }

    @Test
    void refusesASaveWhenSomebodyElseSavedAfterTheRead() {
        Referral referral = submitted();
        repository.add(referral);
        StoredReferral read = repository.findById(referral.id()).orElseThrow();
        Referral first = read.referral().receive(RECEIVER, T0.plusSeconds(60));
        Referral second = read.referral().receive(RECEIVER, T0.plusSeconds(61));

        repository.update(first, read.lockVersion());

        assertThatThrownBy(() -> repository.update(second, read.lockVersion()))
                .isInstanceOf(ReferralConflictException.class);
        assertThat(repository.findById(referral.id()).orElseThrow().referral()).isEqualTo(first);
    }

    @Test
    void aSaveThatWouldLoseHistoryChangesNothing() {
        Referral referral = submitted();
        repository.add(referral);
        save(referral.id(), r -> r.receive(RECEIVER, T0.plusSeconds(60)));
        StoredReferral read = repository.findById(referral.id()).orElseThrow();

        // The referral as it was before the receipt: one entry instead of two
        assertThatThrownBy(() -> repository.update(referral, read.lockVersion()))
                .isInstanceOf(ReferralConflictException.class);

        StoredReferral after = repository.findById(referral.id()).orElseThrow();
        assertThat(after.referral()).isEqualTo(read.referral());
        assertThat(after.lockVersion()).isEqualTo(read.lockVersion());
    }

    /**
     * Two coordinators press the same button at the same time. Exactly one save wins, the other one
     * is refused, and the history has no duplicated entry.
     */
    @Test
    void aConcurrentDoubleUpdateOfOneReferralIsRejected() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 10; round++) {
                Referral referral = submitted();
                repository.add(referral);
                StoredReferral read = repository.findById(referral.id()).orElseThrow();
                CyclicBarrier startTogether = new CyclicBarrier(2);

                List<Future<Boolean>> results = new ArrayList<>();
                for (int attempt = 0; attempt < 2; attempt++) {
                    int second = attempt;
                    results.add(pool.submit((Callable<Boolean>) () -> {
                        Referral changed = read.referral().receive(RECEIVER, T0.plusSeconds(60 + second));
                        startTogether.await(10, TimeUnit.SECONDS);
                        try {
                            repository.update(changed, read.lockVersion());
                            return true;
                        } catch (ReferralConflictException refused) {
                            return false;
                        }
                    }));
                }

                int saved = 0;
                for (Future<Boolean> result : results) {
                    if (result.get(30, TimeUnit.SECONDS)) {
                        saved++;
                    }
                }
                assertThat(saved).as("saves that won in round %d", round).isEqualTo(1);
                StoredReferral stored = repository.findById(referral.id()).orElseThrow();
                assertThat(stored.lockVersion()).isEqualTo(1);
                assertThat(stored.referral().history()).hasSize(2);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // --- helpers

    private static Referral submitted() {
        return Referral.submit(UUID.randomUUID(), PHYSICIAN, PATIENT, HOSPITAL_B,
                ReferralType.INTERNAL, null, "Suspected fracture of the left tibia", T0);
    }

    /** Reads the referral, applies one action and saves it with the lock version that was read. */
    private Referral save(UUID id, java.util.function.UnaryOperator<Referral> action) {
        StoredReferral read = repository.findById(id).orElseThrow();
        Referral changed = action.apply(read.referral());
        repository.update(changed, read.lockVersion());
        return changed;
    }
}
