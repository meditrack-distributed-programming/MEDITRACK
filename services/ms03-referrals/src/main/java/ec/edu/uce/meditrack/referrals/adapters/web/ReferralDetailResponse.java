package ec.edu.uce.meditrack.referrals.adapters.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.query.ReferralDetailView;
import ec.edu.uce.meditrack.referrals.query.ReferralView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A referral with its timeline (schema ReferralDetail of openapi.yaml). */
@JsonInclude(JsonInclude.Include.NON_NULL)
record ReferralDetailResponse(
        UUID id,
        String patientId,
        String originFacilityId,
        String destinationFacilityId,
        String referralType,
        String authorizationCode,
        String summary,
        String status,
        int version,
        String physicianSubject,
        Instant submittedAt,
        Instant updatedAt,
        Instant receiptDeadline,
        List<Entry> history) {

    /** One line of the timeline (schema HistoryEntry). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Entry(
            String action,
            String fromStatus,
            String toStatus,
            int version,
            String actorSubject,
            String actorRole,
            String facilityId,
            String reason,
            Instant occurredAt) {

        static Entry from(HistoryEntry entry) {
            return new Entry(
                    entry.action().name(),
                    entry.fromStatus() == null ? null : entry.fromStatus().name(),
                    entry.toStatus().name(),
                    entry.version(),
                    entry.actorSubject(),
                    entry.actorRole().name(),
                    entry.facilityId().value(),
                    entry.reason(),
                    entry.occurredAt());
        }
    }

    /**
     * The state a command has just stored, with its whole history. A command answers with this, not
     * with a read of the OpenSearch model, which may still be a moment behind.
     */
    static ReferralDetailResponse from(Referral referral) {
        return new ReferralDetailResponse(
                referral.id(),
                referral.patientId().value(),
                referral.originFacilityId().value(),
                referral.destinationFacilityId().value(),
                referral.referralType().name(),
                referral.authorization().map(code -> code.value()).orElse(null),
                referral.summary(),
                referral.status().name(),
                referral.version(),
                referral.physicianSubject(),
                referral.submittedAt(),
                referral.updatedAt(),
                referral.receiptDeadline(),
                referral.history().stream().map(Entry::from).toList());
    }

    static ReferralDetailResponse from(ReferralDetailView detail) {
        ReferralView r = detail.referral();
        return new ReferralDetailResponse(
                r.id(), r.patientId(), r.originFacilityId(), r.destinationFacilityId(),
                r.referralType().name(), r.authorizationCode(), r.summary(), r.status().name(),
                r.version(), r.physicianSubject(), r.submittedAt(), r.updatedAt(), r.receiptDeadline(),
                detail.history().stream().map(Entry::from).toList());
    }
}
