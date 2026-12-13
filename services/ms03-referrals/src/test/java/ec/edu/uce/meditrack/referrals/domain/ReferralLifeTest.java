package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The normal life of a referral, from the submission to the closing, and the path of a correction. */
class ReferralLifeTest {

    @Test
    void aNewReferralIsSubmittedAtVersionOneWithItsFirstHistoryEntry() {
        Referral referral = submitted();

        assertThat(referral.status()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(referral.version()).isEqualTo(1);
        assertThat(referral.originFacilityId()).isEqualTo(CENTER_A);
        assertThat(referral.destinationFacilityId()).isEqualTo(HOSPITAL_B);
        assertThat(referral.physicianSubject()).isEqualTo("sub-physician");
        assertThat(referral.submittedAt()).isEqualTo(T0);
        assertThat(referral.history()).hasSize(1);
        HistoryEntry first = referral.history().get(0);
        assertThat(first.action()).isEqualTo(HistoryAction.SUBMITTED);
        assertThat(first.fromStatus()).isNull();
        assertThat(first.toStatus()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(first.actorRole()).isEqualTo(ActorRole.ORIGINATING_PHYSICIAN);
    }

    @Test
    void theOriginFacilityIsTheOneOfThePhysicianNeverAnotherOne() {
        Referral referral = Referral.submit(ID, PHYSICIAN, PATIENT, HOSPITAL_C, ReferralType.EXTERNAL,
                CODE, "Needs traumatology", T0);

        assertThat(referral.originFacilityId()).isEqualTo(PHYSICIAN.facilityId());
    }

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
    void anActionDoesNotChangeTheReferralItWasCalledOn() {
        Referral before = submitted();

        Referral after = before.receive(RECEIVER, T0.plusSeconds(60));

        assertThat(before.status()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(before.history()).hasSize(1);
        assertThat(after.history()).hasSize(2);
    }

    @Test
    void theReturnKeepsItsReasonInTheHistory() {
        Referral referral = returned();

        assertThat(referral.status()).isEqualTo(ReferralStatus.RETURNED);
        HistoryEntry last = referral.history().get(referral.history().size() - 1);
        assertThat(last.action()).isEqualTo(HistoryAction.RETURNED);
        assertThat(last.reason()).isEqualTo("The patient id is missing a digit");
        assertThat(last.facilityId()).isEqualTo(HOSPITAL_B);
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
    void aResubmissionKeepsWhatWasNotSentAndChangesWhatWas() {
        Referral first = returned();

        Referral unchanged = first.resubmit(PHYSICIAN, null, ReferralType.INTERNAL, null, null, T0.plusSeconds(600));
        Referral changed = first.resubmit(PHYSICIAN, HOSPITAL_C, ReferralType.EXTERNAL, CODE,
                "Better equipped hospital", T0.plusSeconds(600));

        assertThat(unchanged.destinationFacilityId()).isEqualTo(HOSPITAL_B);
        assertThat(unchanged.summary()).isEqualTo(first.summary());
        assertThat(changed.destinationFacilityId()).isEqualTo(HOSPITAL_C);
        assertThat(changed.referralType()).isEqualTo(ReferralType.EXTERNAL);
        assertThat(changed.authorization()).contains(CODE);
        assertThat(changed.summary()).isEqualTo("Better equipped hospital");
        assertThat(changed.id()).isEqualTo(first.id());
        assertThat(changed.originFacilityId()).isEqualTo(first.originFacilityId());
        assertThat(changed.physicianSubject()).isEqualTo(first.physicianSubject());
    }

    @Test
    void aResubmittedReferralCanGoThroughTheWholePathAgain() {
        Referral again = returned().resubmit(PHYSICIAN, null, ReferralType.INTERNAL, null, null,
                T0.plusSeconds(600));

        Referral closed = again.receive(RECEIVER, T0.plusSeconds(660))
                .accept(RECEIVER, T0.plusSeconds(720))
                .close(ORIGIN_COORDINATOR, T0.plusSeconds(780));

        assertThat(closed.status()).isEqualTo(ReferralStatus.CLOSED);
        assertThat(closed.version()).isEqualTo(2);
        assertThat(closed.history()).extracting(HistoryEntry::action).containsExactly(
                HistoryAction.SUBMITTED, HistoryAction.RECEIVED, HistoryAction.RETURNED,
                HistoryAction.RESUBMITTED, HistoryAction.RECEIVED, HistoryAction.ACCEPTED,
                HistoryAction.CLOSED);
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
