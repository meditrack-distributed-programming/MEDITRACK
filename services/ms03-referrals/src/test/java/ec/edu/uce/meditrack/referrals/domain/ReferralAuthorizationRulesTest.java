package ec.edu.uce.meditrack.referrals.domain;

import static ec.edu.uce.meditrack.referrals.domain.ReferralFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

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

    @TestFactory
    Stream<DynamicTest> onlyTheRightRoleOfTheRightFacilityMayDoEachAction() {
        return ACTIONS.stream().flatMap(action -> Arrays.stream(ActorRole.values())
                .flatMap(role -> FACILITIES.stream().map(facility ->
                        DynamicTest.dynamicTest(
                                action.name() + " by " + role + " of " + facility, () -> {
                                    Referral referral = in(action.startsFrom());
                                    Actor actor = new Actor("sub-someone", role, facility);
                                    boolean allowed = role == action.role()
                                            && facility.equals(action.facility());
                                    if (allowed) {
                                        assertThat(action.run().apply(referral, actor)).isNotNull();
                                    } else {
                                        assertThatThrownBy(() -> action.run().apply(referral, actor))
                                                .isInstanceOf(ActionNotAllowedException.class);
                                    }
                                }))));
    }

    @TestFactory
    Stream<DynamicTest> theRoleIsCheckedBeforeTheStatus() {
        // A wrong person gets 403 even when the status would also refuse the action, so a
        // person without rights cannot learn the status of a referral
        Instant now = T0.plusSeconds(500);
        Actor stranger = new Actor("sub-stranger", ActorRole.RECEIVING_COORDINATOR, HOSPITAL_C);
        return Stream.of(
                DynamicTest.dynamicTest("accept a submitted referral as a stranger", () ->
                        assertThatThrownBy(() -> submitted().accept(stranger, now))
                                .isInstanceOf(ActionNotAllowedException.class)),
                DynamicTest.dynamicTest("close a submitted referral as a stranger", () ->
                        assertThatThrownBy(() -> submitted().close(stranger, now))
                                .isInstanceOf(ActionNotAllowedException.class)));
    }

    @TestFactory
    Stream<DynamicTest> onlyAPhysicianCanSendAReferral() {
        return Arrays.stream(ActorRole.values()).filter(role -> role != ActorRole.ORIGINATING_PHYSICIAN)
                .map(role -> DynamicTest.dynamicTest("send as " + role, () ->
                        assertThatThrownBy(() -> Referral.submit(ID,
                                new Actor("sub-x", role, CENTER_A), PATIENT, HOSPITAL_B,
                                ReferralType.INTERNAL, null, "Summary", T0))
                                .isInstanceOf(ActionNotAllowedException.class)));
    }

    @org.junit.jupiter.api.Test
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
