package ec.edu.uce.meditrack.referrals.domain;

import java.time.Instant;
import java.util.UUID;

/** Referrals and people used by the tests of the domain. The origin is center-a and the destination hospital-b. */
public final class ReferralFixtures {

    public static final UUID ID = UUID.fromString("3f6b1c1e-5b0e-4a8e-9d6e-0f6b2a7d9c11");
    public static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    public static final FacilityId CENTER_A = new FacilityId("center-a");
    public static final FacilityId HOSPITAL_B = new FacilityId("hospital-b");
    public static final FacilityId HOSPITAL_C = new FacilityId("hospital-c");
    public static final PatientId PATIENT = new PatientId("PAT-SYN-0001");
    public static final AuthorizationCode CODE = new AuthorizationCode("AUTH-2026-0042");

    public static final Actor PHYSICIAN = new Actor("sub-physician", ActorRole.ORIGINATING_PHYSICIAN, CENTER_A);
    public static final Actor ORIGIN_COORDINATOR =
            new Actor("sub-origin-coordinator", ActorRole.ORIGINATING_COORDINATOR, CENTER_A);
    public static final Actor RECEIVER = new Actor("sub-receiver", ActorRole.RECEIVING_COORDINATOR, HOSPITAL_B);

    private ReferralFixtures() {}

    public static Referral submitted() {
        return Referral.submit(ID, PHYSICIAN, PATIENT, HOSPITAL_B, ReferralType.INTERNAL, null,
                "Suspected fracture of the left tibia", T0);
    }

    public static Referral received() {
        return submitted().receive(RECEIVER, T0.plusSeconds(60));
    }

    public static Referral accepted() {
        return received().accept(RECEIVER, T0.plusSeconds(120));
    }

    public static Referral returned() {
        return received().returnForCorrection(RECEIVER, "The patient id is missing a digit", T0.plusSeconds(120));
    }

    public static Referral closed() {
        return accepted().close(ORIGIN_COORDINATOR, T0.plusSeconds(180));
    }

    /** A referral that is in the given status. */
    public static Referral in(ReferralStatus status) {
        return switch (status) {
            case SUBMITTED -> submitted();
            case RECEIVED -> received();
            case ACCEPTED -> accepted();
            case RETURNED -> returned();
            case CLOSED -> closed();
        };
    }
}
