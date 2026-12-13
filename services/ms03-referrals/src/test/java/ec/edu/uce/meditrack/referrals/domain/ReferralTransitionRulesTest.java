package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/**
 * Every action against every status, as a table: only one status allows each action and every
 * other combination is refused with {@link InvalidTransitionException}. A closed referral therefore
 * accepts nothing.
 */
class ReferralTransitionRulesTest {

    private record Action(
            String name, ReferralStatus allowedFrom, ReferralStatus resultingStatus,
            BiFunction<Referral, Instant, Referral> run) {}

    private static final List<Action> ACTIONS = List.of(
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

    @Test
    void eachActionIsAllowedFromOneStatusOnly() {
        Instant now = T0.plusSeconds(1000);
        for (Action action : ACTIONS) {
            for (ReferralStatus status : ReferralStatus.values()) {
                Referral referral = in(status);
                String combination = action.name() + " from " + status;
                if (status == action.allowedFrom()) {
                    assertThat(action.run().apply(referral, now).status()).as(combination)
                            .isEqualTo(action.resultingStatus());
                } else {
                    assertThatThrownBy(() -> action.run().apply(referral, now)).as(combination)
                            .isInstanceOf(InvalidTransitionException.class)
                            .hasMessageContaining("is in status " + status);
                }
            }
        }
    }
}
