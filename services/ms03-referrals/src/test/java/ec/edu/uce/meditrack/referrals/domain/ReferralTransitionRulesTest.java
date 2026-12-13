package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Every action against every status, as a table: only one status allows each action and every
 * other combination is refused with {@link InvalidTransitionException}.
 */
class ReferralTransitionRulesTest {

    private record Action(
            String name, ReferralStatus allowedFrom, ReferralStatus resultingStatus,
            BiFunction<Referral, Instant, Referral> run) {}

    private static final java.util.List<Action> ACTIONS = java.util.List.of(
            new Action("receive", ReferralStatus.SUBMITTED, ReferralStatus.RECEIVED,
                    (referral, now) -> referral.receive(RECEIVER, now)),
            new Action("accept", ReferralStatus.RECEIVED, ReferralStatus.ACCEPTED,
                    (referral, now) -> referral.accept(RECEIVER, now)),
            new Action("return", ReferralStatus.RECEIVED, ReferralStatus.RETURNED,
                    (referral, now) -> referral.returnForCorrection(RECEIVER, "Please correct it", now)),
            new Action("resubmit", ReferralStatus.RETURNED, ReferralStatus.SUBMITTED,
                    (referral, now) -> referral.resubmit(PHYSICIAN, null, referral.referralType(), null, null, now)),
            new Action("close", ReferralStatus.ACCEPTED, ReferralStatus.CLOSED,
                    (referral, now) -> referral.close(ORIGIN_COORDINATOR, now)));

    @TestFactory
    Stream<DynamicTest> eachActionIsAllowedFromOneStatusOnly() {
        Instant now = T0.plusSeconds(1000);
        return ACTIONS.stream().flatMap(action -> java.util.Arrays.stream(ReferralStatus.values())
                .map(status -> DynamicTest.dynamicTest(action.name() + " from " + status, () -> {
                    Referral referral = in(status);
                    if (status == action.allowedFrom()) {
                        assertThat(action.run().apply(referral, now).status())
                                .isEqualTo(action.resultingStatus());
                    } else {
                        assertThatThrownBy(() -> action.run().apply(referral, now))
                                .isInstanceOf(InvalidTransitionException.class)
                                .hasMessageContaining("is in status " + status);
                    }
                })));
    }

    @TestFactory
    Stream<DynamicTest> aClosedReferralCannotChangeAnymore() {
        Instant now = T0.plusSeconds(1000);
        return ACTIONS.stream().map(action -> DynamicTest.dynamicTest(
                action.name() + " a closed referral", () ->
                        assertThatThrownBy(() -> action.run().apply(closed(), now))
                                .isInstanceOf(InvalidTransitionException.class)));
    }

    @org.junit.jupiter.api.Test
    void aRefusedActionLeavesTheReferralAsItWas() {
        Referral referral = submitted();

        assertThatThrownBy(() -> referral.accept(RECEIVER, T0.plusSeconds(10)))
                .isInstanceOf(InvalidTransitionException.class);

        assertThat(referral.status()).isEqualTo(ReferralStatus.SUBMITTED);
        assertThat(referral.history()).hasSize(1);
    }
}
