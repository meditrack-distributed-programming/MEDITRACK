package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The normal life of a referral, from the submission to the closing, and the path of a correction. */
class ReferralLifeTest {

    @Test
    void theHappyPathEndsClosedAndKeepsEveryStepInOrder() {
        Referral referral = closed();

        assertThat(referral.status()).isEqualTo(ReferralStatus.CLOSED);
        assertThat(referral.version()).isEqualTo(1);
        assertThat(referral.history()).extracting(HistoryEntry::action).containsExactly(
                HistoryAction.SUBMITTED, HistoryAction.RECEIVED, HistoryAction.ACCEPTED,
                HistoryAction.CLOSED);
        assertThat(referral.history()).extracting(HistoryEntry::toStatus).containsExactly(
                ReferralStatus.SUBMITTED, ReferralStatus.RECEIVED, ReferralStatus.ACCEPTED,
                ReferralStatus.CLOSED);
        assertThat(referral.updatedAt()).isEqualTo(T0.plusSeconds(180));
    }

    @Test
    void aResubmissionRaisesTheVersionAndKeepsTheWholeHistory() {
        Referral first = returned();

        Referral again = first.resubmit(PHYSICIAN, null, ReferralType.INTERNAL, null, null,
                T0.plusSeconds(600));

        assertThat(again.status()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(again.version()).isEqualTo(2);
        assertThat(again.history()).hasSize(first.history().size() + 1);
        assertThat(again.history().subList(0, first.history().size())).isEqualTo(first.history());
        HistoryEntry last = again.history().get(again.history().size() - 1);
        assertThat(last.action()).isEqualTo(HistoryAction.RESUBMITTED);
        assertThat(last.fromStatus()).isEqualTo(ReferralStatus.RETURNED);
        assertThat(last.version()).isEqualTo(2);
        // The first entries still say version 1
        assertThat(again.history().get(0).version()).isEqualTo(1);
    }

    @Test
    void theReceiptDeadlineIs24HoursAfterTheLastSubmission() {
        Referral first = submitted();
        Referral again = returned().resubmit(PHYSICIAN, null, ReferralType.INTERNAL, null, null,
                T0.plusSeconds(600));

        assertThat(first.receiptDeadline()).isEqualTo(T0.plus(Duration.ofHours(24)));
        // The clock starts again at the resubmission
        assertThat(again.receiptDeadline()).isEqualTo(T0.plusSeconds(600).plus(Duration.ofHours(24)));
    }
}
