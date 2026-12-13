package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** A referral is overdue when the destination has not confirmed it 24 hours after the submission. */
class ReceiptOverdueTest {

    private static final Duration DAY = Duration.ofHours(24);

    @Test
    void aSubmittedReferralIsNotOverdueBeforeTheDeadline() {
        assertThat(submitted().isReceiptOverdue(T0.plus(DAY).minusSeconds(1))).isFalse();
    }

    @Test
    void aSubmittedReferralIsOverdueAtTheDeadlineAndAfter() {
        assertThat(submitted().isReceiptOverdue(T0.plus(DAY))).isTrue();
        assertThat(submitted().isReceiptOverdue(T0.plus(DAY).plusSeconds(1))).isTrue();
    }

    @Test
    void aReceivedReferralIsNeverOverdue() {
        assertThat(received().isReceiptOverdue(T0.plus(DAY).plusSeconds(10))).isFalse();
    }

    @Test
    void everyStatusButSubmittedIsNeverOverdue() {
        for (ReferralStatus status : ReferralStatus.values()) {
            if (status != ReferralStatus.SUBMITTED) {
                assertThat(in(status).isReceiptOverdue(T0.plus(DAY.multipliedBy(10)))).isFalse();
            }
        }
    }

    @Test
    void aResubmissionStartsTheClockAgain() {
        Referral again = returned().resubmit(PHYSICIAN, null, ReferralType.INTERNAL, null, null,
                T0.plus(DAY));

        assertThat(again.isReceiptOverdue(T0.plus(DAY).plusSeconds(60))).isFalse();
        assertThat(again.isReceiptOverdue(T0.plus(DAY).plus(DAY))).isTrue();
    }
}
