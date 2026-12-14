package ec.edu.uce.meditrack.referrals.ports.out;

import java.util.UUID;

/**
 * An event of the outbox that has not been published yet.
 *
 * @param id the event_id of the message
 * @param aggregateId the referral id; it is the Kafka key, so the events of a referral keep their order
 * @param type the event_type of the message
 * @param payload the whole message, as JSON text
 * @param attempts how many times its publication already failed
 */
public record PendingEvent(UUID id, UUID aggregateId, String type, String payload, int attempts) {}
