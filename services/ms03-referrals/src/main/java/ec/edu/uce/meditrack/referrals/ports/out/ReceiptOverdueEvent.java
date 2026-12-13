package ec.edu.uce.meditrack.referrals.ports.out;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The event {@code ReceiptOverdue}. Nobody asked for it, so it has no actor and no request; the
 * correlation id is made from the referral id.
 */
public record ReceiptOverdueEvent(UUID eventId, OverdueAlert alert, Instant occurredAt) {

    public ReceiptOverdueEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(alert, "alert");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    public String correlationId() {
        return "overdue-" + alert.referralId();
    }
}
