package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/**
 * Who may do what, as a table. Each action belongs to one role of one facility: the physician and
 * the coordinator of the origin, or the coordinator of the destination. Any other combination of
 * role and facility is refused with {@link ActionNotAllowedException}, even when the status would
 * allow the action.
 */
class ReferralAuthorizationRulesTest {

    private record Action(
            String name, ReferralStatus startsFrom, ActorRole role, FacilityId facility,
            BiFunction<Referral, Actor, Referral> run) {}

    private static final List<Action> ACTIONS = List.of(
            new Action("receive", ReferralStatus.SUBMITTED, ActorRole.RECEIVING_COORDINATOR, HOSPITAL_B,
                    (referral, actor) -> referral.receive(actor, T0.plusSeconds(500))),
            new Action("accept", ReferralStatus.RECEIVED, ActorRole.RECEIVING_COORDINATOR, HOSPITAL_B,
                    (referral, actor) -> referral.accept(actor, T0.plusSeconds(500))),
            new Action("return", ReferralStatus.RECEIVED, ActorRole.RECEIVING_COORDINATOR, HOSPITAL_B,
                    (referral, actor) -> referral.returnForCorrection(actor, "Please correct it", T0.plusSeconds(500))),
            new Action("resubmit", ReferralStatus.RETURNED, ActorRole.ORIGINATING_PHYSICIAN, CENTER_A,
                    (referral, actor) -> referral.resubmit(actor, null, referral.referralType(), null, null, T0.plusSeconds(500))),
            new Action("close", ReferralStatus.ACCEPTED, ActorRole.ORIGINATING_COORDINATOR, CENTER_A,
                    (referral, actor) -> referral.close(actor, T0.plusSeconds(500))));

    private static final List<FacilityId> FACILITIES = List.of(CENTER_A, HOSPITAL_B, HOSPITAL_C);

    @Test
    void onlyTheRightRoleOfTheRightFacilityMayDoEachAction() {
        // Every action, by every role, of every facility
        for (Action action : ACTIONS) {
            for (ActorRole role : ActorRole.values()) {
                for (FacilityId facility : FACILITIES) {
                    Referral referral = in(action.startsFrom());
                    Actor actor = new Actor("sub-someone", role, facility);
                    String combination = action.name() + " by " + role + " of " + facility;
                    if (role == action.role() && facility.equals(action.facility())) {
                        assertThat(action.run().apply(referral, actor)).as(combination).isNotNull();
                    } else {
                        assertThatThrownBy(() -> action.run().apply(referral, actor)).as(combination)
                                .isInstanceOf(ActionNotAllowedException.class);
                    }
                }
            }
        }
    }

    @Test
    void anotherPhysicianOfTheOriginMayResubmit() {
        Actor colleague = new Actor("sub-colleague", ActorRole.ORIGINATING_PHYSICIAN, CENTER_A);

        Referral again = returned().resubmit(colleague, null, ReferralType.INTERNAL, null, null,
                T0.plusSeconds(500));

        assertThat(again.status()).isEqualTo(ReferralStatus.SUBMITTED);
        // The referral keeps the physician who first sent it; the colleague is in the history
        assertThat(again.physicianSubject()).isEqualTo("sub-physician");
        assertThat(again.history().get(again.history().size() - 1).actorSubject())
                .isEqualTo("sub-colleague");
    }
}
