package ec.edu.uce.meditrack.referrals.adapters.persistence;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.HOSPITAL_B;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.ORIGIN_COORDINATOR;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.PATIENT;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.PHYSICIAN;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.RECEIVER;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import ec.edu.uce.meditrack.referrals.domain.HistoryAction;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralConflictException;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.StoredReferral;
import java.util.UUID;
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
