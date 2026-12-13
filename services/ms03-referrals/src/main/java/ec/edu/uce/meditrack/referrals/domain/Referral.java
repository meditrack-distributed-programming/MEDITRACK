package ec.edu.uce.meditrack.referrals.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A request of a physician to send a patient to another facility, and everything that happened to
 * it afterwards.
 *
 * <p>A referral never changes: every action returns a new referral and the old one stays as it was.
 * Each action first checks who does it (role and facility, otherwise {@link
 * ActionNotAllowedException}) and then the status it starts from (otherwise {@link
 * InvalidTransitionException}).
 *
 * <pre>
 *   SUBMITTED --receive--> RECEIVED --accept--> ACCEPTED --close--> CLOSED
 *       ^                     |
 *       +-----resubmit-- RETURNED &lt;--return--+
 * </pre>
 *
 * <p>The checks that need other services (the destination exists, is active and offers
 * traumatology, and the network of both facilities) are not made here: the use case makes them and
 * gives the result to the referral.
 *
 * @param authorizationCode null when the referral has none; use {@link #authorization()}
 * @param version business version: starts at 1 and grows by one at each resubmission
 * @param submittedAt moment of the last submission, first or resubmission
 * @param history oldest first; an entry is never changed or removed
 */
public record Referral(
        UUID id,
        PatientId patientId,
        FacilityId originFacilityId,
        FacilityId destinationFacilityId,
        ReferralType referralType,
        AuthorizationCode authorizationCode,
        String summary,
        ReferralStatus status,
        int version,
        String physicianSubject,
        Instant submittedAt,
        Instant updatedAt,
        List<HistoryEntry> history) {

    /** Time the destination has to confirm that it received the referral. */
    public static final Duration RECEIPT_WINDOW = Duration.ofHours(24);

    /** Longest summary or return reason. */
    public static final int MAX_TEXT = 500;

    public Referral {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(patientId, "patientId");
        Objects.requireNonNull(originFacilityId, "originFacilityId");
        Objects.requireNonNull(destinationFacilityId, "destinationFacilityId");
        Objects.requireNonNull(referralType, "referralType");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(physicianSubject, "physicianSubject");
        Objects.requireNonNull(submittedAt, "submittedAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        summary = text(summary, "The summary");
        if (version < 1) {
            throw new InvalidReferralException("The version starts at 1");
        }
        if (originFacilityId.equals(destinationFacilityId)) {
            throw new InvalidReferralException("The destination must differ from the origin");
        }
        if (referralType == ReferralType.EXTERNAL && authorizationCode == null) {
            throw new InvalidReferralException(
                    "An external referral needs an authorization code");
        }
        history = List.copyOf(history);
        if (history.isEmpty()) {
            throw new InvalidReferralException("A referral has at least its submission in the history");
        }
    }

    // --- the actions

    /**
     * A physician sends a new referral from the facility they work in.
     *
     * @param referralType decided by the use case from the networks of both facilities
     * @param authorizationCode required when the type is EXTERNAL, otherwise may be null
     */
    public static Referral submit(
            UUID id,
            Actor physician,
            PatientId patientId,
            FacilityId destination,
            ReferralType referralType,
            AuthorizationCode authorizationCode,
            String summary,
            Instant now) {
        requireCanSubmit(physician);
        HistoryEntry first = entry(HistoryAction.SUBMITTED, null, ReferralStatus.SUBMITTED, 1,
                physician, null, now);
        return new Referral(id, patientId, physician.facilityId(), destination, referralType,
                authorizationCode, summary, ReferralStatus.SUBMITTED, 1, physician.subject(),
                now, now, List.of(first));
    }

    /**
     * Fails with {@link ActionNotAllowedException} unless the actor is a physician. The use case calls
     * it first, so a person who may not send a referral never causes a call to another service.
     */
    public static void requireCanSubmit(Actor physician) {
        requireRole(physician, ActorRole.ORIGINATING_PHYSICIAN, physician.facilityId(), "send a referral");
    }

    /** The coordinator of the destination confirms that the referral arrived. */
    public Referral receive(Actor coordinator, Instant now) {
        requireRole(coordinator, ActorRole.RECEIVING_COORDINATOR, destinationFacilityId, "receive a referral");
        requireStatus(HistoryAction.RECEIVED, ReferralStatus.SUBMITTED);
        return moveTo(ReferralStatus.RECEIVED, HistoryAction.RECEIVED, coordinator, null, now);
    }

    /** The coordinator of the destination agrees to take the patient. */
    public Referral accept(Actor coordinator, Instant now) {
        requireRole(coordinator, ActorRole.RECEIVING_COORDINATOR, destinationFacilityId, "accept a referral");
        requireStatus(HistoryAction.ACCEPTED, ReferralStatus.RECEIVED);
        return moveTo(ReferralStatus.ACCEPTED, HistoryAction.ACCEPTED, coordinator, null, now);
    }

    /** The coordinator of the destination asks the origin to correct the referral. */
    public Referral returnForCorrection(Actor coordinator, String reason, Instant now) {
        requireRole(coordinator, ActorRole.RECEIVING_COORDINATOR, destinationFacilityId, "return a referral");
        requireStatus(HistoryAction.RETURNED, ReferralStatus.RECEIVED);
        return moveTo(ReferralStatus.RETURNED, HistoryAction.RETURNED, coordinator,
                text(reason, "The reason"), now);
    }

    /**
     * A physician of the origin corrects a returned referral and sends it again. The version grows
     * by one, the history keeps every earlier entry and the receipt deadline starts again.
     *
     * @param destination the new destination, or null to keep the current one
     * @param referralType the type for the final destination, decided by the use case
     * @param authorizationCode the new code, or null to keep the current one
     * @param summary the new summary, or null to keep the current one
     */
    public Referral resubmit(
            Actor physician,
            FacilityId destination,
            ReferralType referralType,
            AuthorizationCode authorizationCode,
            String summary,
            Instant now) {
        requireCanResubmit(physician);
        int next = version + 1;
        List<HistoryEntry> longer = new ArrayList<>(history);
        longer.add(entry(HistoryAction.RESUBMITTED, status, ReferralStatus.SUBMITTED, next,
                physician, null, now));
        return new Referral(id, patientId, originFacilityId,
                destination != null ? destination : destinationFacilityId,
                referralType,
                authorizationCode != null ? authorizationCode : this.authorizationCode,
                summary != null ? summary : this.summary,
                ReferralStatus.SUBMITTED, next, physicianSubject, now, now, longer);
    }

    /**
     * Fails unless the actor is a physician of the origin and the referral is RETURNED. The use case
     * calls it before it asks the catalog anything, so a person who may not resubmit never causes a
     * call to another service.
     */
    public void requireCanResubmit(Actor physician) {
        requireRole(physician, ActorRole.ORIGINATING_PHYSICIAN, originFacilityId, "resubmit a referral");
        requireStatus(HistoryAction.RESUBMITTED, ReferralStatus.RETURNED);
    }

    /** The coordinator of the origin closes an accepted referral. Nothing can change afterwards. */
    public Referral close(Actor coordinator, Instant now) {
        requireRole(coordinator, ActorRole.ORIGINATING_COORDINATOR, originFacilityId, "close a referral");
        requireStatus(HistoryAction.CLOSED, ReferralStatus.ACCEPTED);
        return moveTo(ReferralStatus.CLOSED, HistoryAction.CLOSED, coordinator, null, now);
    }

    // --- questions

    public Optional<AuthorizationCode> authorization() {
        return Optional.ofNullable(authorizationCode);
    }

    /** The moment by which the destination should have confirmed the receipt. */
    public Instant receiptDeadline() {
        return submittedAt.plus(RECEIPT_WINDOW);
    }

    /** True when the referral still waits for its receipt after the deadline. */
    public boolean isReceiptOverdue(Instant now) {
        return status == ReferralStatus.SUBMITTED && !now.isBefore(receiptDeadline());
    }

    // --- internals

    private Referral moveTo(
            ReferralStatus to, HistoryAction action, Actor actor, String reason, Instant now) {
        List<HistoryEntry> longer = new ArrayList<>(history);
        longer.add(entry(action, status, to, version, actor, reason, now));
        return new Referral(id, patientId, originFacilityId, destinationFacilityId, referralType,
                authorizationCode, summary, to, version, physicianSubject, submittedAt, now, longer);
    }

    private static HistoryEntry entry(
            HistoryAction action,
            ReferralStatus from,
            ReferralStatus to,
            int version,
            Actor actor,
            String reason,
            Instant now) {
        return new HistoryEntry(action, from, to, version, actor.subject(), actor.role(),
                actor.facilityId(), reason, now);
    }

    private static void requireRole(Actor actor, ActorRole role, FacilityId facility, String what) {
        if (actor.role() != role || !actor.facilityId().equals(facility)) {
            throw new ActionNotAllowedException(
                    "Only the " + role + " of facility " + facility + " can " + what);
        }
    }

    private void requireStatus(HistoryAction action, ReferralStatus expected) {
        if (status != expected) {
            throw new InvalidTransitionException(action, status);
        }
    }

    private static String text(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new InvalidReferralException(name + " is required");
        }
        String trimmed = value.strip();
        if (trimmed.length() > MAX_TEXT) {
            throw new InvalidReferralException(name + " has at most " + MAX_TEXT + " characters");
        }
        return trimmed;
    }
}
