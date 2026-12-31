package ec.edu.uce.meditrack.audit.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The parser keeps the envelope and the actor of an event of MS-03, and nothing clinical. */
class AuditEventParserTest {

    private static final AuditConsumerProperties.Source REFERRALS =
            new AuditConsumerProperties.Source("meditrack.referrals.v1", "ms03", "referral");

    private final AuditEventParser parser = new AuditEventParser(JsonMapper.builder().build());

    @Test
    void anEventOfAPersonKeepsWhoDidWhatToWhichReferralAndWhen() {
        // A ReferralReturned as MS-03 publishes it, with a summary and a reason that must not be kept
        String message = """
                {"event_id":"6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c",
                 "event_type":"ReferralReturned",
                 "aggregate_id":"0b7f3c1e-2a4d-4e6f-9a8b-1c2d3e4f5a6b",
                 "version":2,
                 "timestamp_utc":"2026-12-31T15:04:05Z",
                 "correlation_id":"req-42",
                 "schema_version":"1",
                 "payload":{"referral_id":"0b7f3c1e-2a4d-4e6f-9a8b-1c2d3e4f5a6b",
                            "patient_id":"PAT-SYN-0001","summary":"Suspected fracture",
                            "reason":"Missing X-ray","status":"RETURNED","version":2,
                            "actor_subject":"sub-receiver","actor_role":"RECEIVING_COORDINATOR"}}
                """;

        AuditRecord record = parser.parse(message, REFERRALS);

        assertThat(record).isEqualTo(new AuditRecord(
                UUID.fromString("6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c"), "ms03", "REFERRAL_RETURNED",
                "referral", "0b7f3c1e-2a4d-4e6f-9a8b-1c2d3e4f5a6b", "sub-receiver",
                "RECEIVING_COORDINATOR", Instant.parse("2026-12-31T15:04:05Z"), "req-42"));
        // The record has no field where the patient, the summary or the reason could be kept
        assertThat(record.toString()).doesNotContain("PAT-SYN-0001", "Suspected", "X-ray");
    }

    @Test
    void anAlertWithoutActorIsBySystemAndAMessageWithoutEnvelopeIsRefused() {
        String overdue = """
                {"event_id":"9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
                 "event_type":"ReceiptOverdue",
                 "aggregate_id":"0b7f3c1e-2a4d-4e6f-9a8b-1c2d3e4f5a6b",
                 "version":1,"timestamp_utc":"2027-01-01T15:04:05Z","schema_version":"1",
                 "payload":{"referral_id":"0b7f3c1e-2a4d-4e6f-9a8b-1c2d3e4f5a6b","hours_overdue":1}}
                """;

        AuditRecord record = parser.parse(overdue, REFERRALS);

        assertThat(record.action()).isEqualTo("RECEIPT_OVERDUE");
        assertThat(record.actorSubject()).isEqualTo(AuditRecord.SYSTEM_ACTOR);
        assertThat(record.actorRole()).isEqualTo(AuditRecord.SYSTEM_ROLE);
        assertThat(record.correlationId()).isNull();
        assertThatThrownBy(() -> parser.parse("{\"payload\":{}}", REFERRALS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parse("this is not json", REFERRALS))
                .isInstanceOf(RuntimeException.class);
    }
}
