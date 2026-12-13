package ec.edu.uce.meditrack.referrals.adapters.persistence;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.HOSPITAL_B;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.PATIENT;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.PHYSICIAN;
import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.TestcontainersConfiguration;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEventType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A referral and its event are written together: both stay, or neither does. This is what keeps the
 * outbox honest: an event never announces a change that was not stored, and no change is stored
 * without its event.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class TransactionalUnitOfWorkTest {

    @Autowired
    private UnitOfWork unitOfWork;

    @Autowired
    private ReferralRepository referrals;

    @Autowired
    private EventOutbox outbox;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void theReferralAndItsEventAreStoredTogether() {
        Referral referral = newReferral();

        unitOfWork.run(() -> {
            referrals.add(referral);
            outbox.append(eventOf(referral, "corr-1"));
            return referral;
        });

        assertThat(referrals.findById(referral.id())).isPresent();
        assertThat(eventsOf(referral)).isEqualTo(1);
    }

    @Test
    void ifTheEventCannotBeStoredTheReferralIsNotStoredEither() {
        Referral referral = newReferral();

        assertThatThrownBy(() -> unitOfWork.run(() -> {
            referrals.add(referral);
            // A correlation id with a space breaks the rule of the table
            outbox.append(eventOf(referral, "bad id"));
            return referral;
        })).isInstanceOf(RuntimeException.class);

        assertThat(referrals.findById(referral.id())).isEmpty();
        assertThat(eventsOf(referral)).isZero();
    }

    private static Referral newReferral() {
        return Referral.submit(UUID.randomUUID(), PHYSICIAN, PATIENT, HOSPITAL_B,
                ReferralType.INTERNAL, null, "Suspected fracture", T0);
    }

    private static ReferralEvent eventOf(Referral referral, String correlationId) {
        return new ReferralEvent(UUID.randomUUID(), ReferralEventType.SUBMITTED, referral, PHYSICIAN,
                null, T0, correlationId);
    }

    private int eventsOf(Referral referral) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Integer.class,
                referral.id());
    }
}
