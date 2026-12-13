package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
    void theSummaryHasAtMost500Characters() {
        assertThatCode(() -> submit(HOSPITAL_B, ReferralType.INTERNAL, null, "x".repeat(500)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> submit(HOSPITAL_B, ReferralType.INTERNAL, null, "x".repeat(501)))
                .isInstanceOf(InvalidReferralException.class)
                .hasMessageContaining("at most 500");
    }

    @ParameterizedTest
    // A real name or a national ID is never accepted: only synthetic patients
    @ValueSource(strings = {"PAT-SYN-001", "Maria Lopez", "1234567890"})
    void aPatientIdMustHaveTheSyntheticFormat(String value) {
        assertThatThrownBy(() -> new PatientId(value)).isInstanceOf(InvalidReferralException.class);
    }
}
