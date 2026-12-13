package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** The values of a referral and the rules that depend only on them. */
class ReferralValidationTest {

    private static Referral submit(FacilityId destination, ReferralType type, AuthorizationCode code,
            String summary) {
        return Referral.submit(ID, PHYSICIAN, PATIENT, destination, type, code, summary, T0);
    }

    @Test
    void theDestinationMustDifferFromTheOrigin() {
        assertThatThrownBy(() -> submit(CENTER_A, ReferralType.INTERNAL, null, "Summary"))
                .isInstanceOf(InvalidReferralException.class)
                .hasMessageContaining("destination must differ");
    }

    @Test
    void anExternalReferralNeedsAnAuthorizationCode() {
        assertThatThrownBy(() -> submit(HOSPITAL_C, ReferralType.EXTERNAL, null, "Summary"))
                .isInstanceOf(InvalidReferralException.class)
                .hasMessageContaining("authorization code");

        assertThat(submit(HOSPITAL_C, ReferralType.EXTERNAL, CODE, "Summary").authorization())
                .contains(CODE);
    }

    @Test
    void anInternalReferralDoesNotNeedACode() {
        assertThat(submit(HOSPITAL_B, ReferralType.INTERNAL, null, "Summary").authorization()).isEmpty();
    }

    @Test
    void aResubmissionIsCheckedWithTheFinalValues() {
        Referral returned = returned();

        // Changing to another network without a code is refused
        assertThatThrownBy(() -> returned.resubmit(PHYSICIAN, HOSPITAL_C, ReferralType.EXTERNAL, null, null, T0.plusSeconds(600)))
                .isInstanceOf(InvalidReferralException.class);
        // Sending it back to the origin is refused
        assertThatThrownBy(() -> returned.resubmit(PHYSICIAN, CENTER_A, ReferralType.INTERNAL, null, null, T0.plusSeconds(600)))
                .isInstanceOf(InvalidReferralException.class);
        // A blank summary is refused
        assertThatThrownBy(() -> returned.resubmit(PHYSICIAN, null, ReferralType.INTERNAL, null, "  ", T0.plusSeconds(600)))
                .isInstanceOf(InvalidReferralException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void theSummaryIsRequired(String summary) {
        assertThatThrownBy(() -> submit(HOSPITAL_B, ReferralType.INTERNAL, null, summary))
                .isInstanceOf(InvalidReferralException.class)
                .hasMessageContaining("summary is required");
    }

    @Test
    void theSummaryHasAtMost500Characters() {
        assertThatCode(() -> submit(HOSPITAL_B, ReferralType.INTERNAL, null, "x".repeat(500)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> submit(HOSPITAL_B, ReferralType.INTERNAL, null, "x".repeat(501)))
                .isInstanceOf(InvalidReferralException.class)
                .hasMessageContaining("at most 500");
    }

    @Test
    void theSummaryIsTrimmed() {
        assertThat(submit(HOSPITAL_B, ReferralType.INTERNAL, null, "  Fracture  ").summary())
                .isEqualTo("Fracture");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void theReasonOfAReturnIsRequired(String reason) {
        Referral received = received();

        assertThatThrownBy(() -> received.returnForCorrection(RECEIVER, reason, T0.plusSeconds(10)))
                .isInstanceOf(InvalidReferralException.class)
                .hasMessageContaining("reason is required");
        assertThat(received.status()).isEqualTo(ReferralStatus.RECEIVED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PAT-SYN-001", "pat-syn-0001", "PAT-SYNT-0001", "PAT-SYN-00012",
            "Maria Lopez", "1234567890", "PAT-SYN-0001 "})
    void aPatientIdMustHaveTheSyntheticFormat(String value) {
        assertThatThrownBy(() -> new PatientId(value)).isInstanceOf(InvalidReferralException.class);
    }

    @Test
    void aValidPatientIdIsAccepted() {
        assertThat(new PatientId("PAT-SYN-0004").value()).isEqualTo("PAT-SYN-0004");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"ab", "Hospital-B", "hospital_b", "-hospital", "hospital-", "hos pital",
            "hospital--b", "this-facility-code-is-much-too-long-to-be-valid-at-all"})
    void aFacilityIdMustHaveTheFormatOfMs02(String value) {
        assertThatThrownBy(() -> new FacilityId(value)).isInstanceOf(InvalidReferralException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"center-a", "hospital-b", "abc", "clinic-d2"})
    void aValidFacilityIdIsAccepted(String value) {
        assertThat(new FacilityId(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "auth-2026-0042", "AUTH 2026 0042", "AAAAAAAAAAAAAAAAAAAAA"})
    void anAuthorizationCodeMustHaveTheRightFormat(String value) {
        assertThatThrownBy(() -> new AuthorizationCode(value)).isInstanceOf(InvalidReferralException.class);
    }

    @Test
    void aReferralNeedsAtLeastItsSubmissionInTheHistory() {
        Referral referral = submitted();

        assertThatThrownBy(() -> new Referral(referral.id(), referral.patientId(),
                referral.originFacilityId(), referral.destinationFacilityId(), referral.referralType(),
                null, referral.summary(), referral.status(), 1, referral.physicianSubject(),
                referral.submittedAt(), referral.updatedAt(), java.util.List.of()))
                .isInstanceOf(InvalidReferralException.class);
    }

    @Test
    void theHistoryCannotBeChangedFromOutside() {
        Referral referral = submitted();

        assertThatThrownBy(() -> referral.history().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theActorNeedsASubject() {
        assertThatThrownBy(() -> new Actor(" ", ActorRole.ORIGINATING_PHYSICIAN, CENTER_A))
                .isInstanceOf(InvalidReferralException.class);
    }
}
