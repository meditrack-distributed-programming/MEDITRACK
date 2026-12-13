package ec.edu.uce.meditrack.referrals.ports.out;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Something that happened to a referral and must reach the other services. It carries the whole
 * state of the referral after the change, so a consumer never has to ask this service again.
 *
 * @param eventId unique id; a consumer that sees it twice does not repeat the work
 * @param referral the referral after the change
 * @param actor who caused the change
 * @param reason only for {@link ReferralEventType#RETURNED}
 * @param correlationId the id of the request that caused the event, to follow it in the logs
 */
public record ReferralEvent(
        UUID eventId,
        ReferralEventType type,
        Referral referral,
        Actor actor,
        String reason,
        Instant occurredAt,
        String correlationId) {

    public ReferralEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(referral, "referral");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(correlationId, "correlationId");
    }
}
