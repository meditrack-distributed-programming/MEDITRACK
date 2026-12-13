# Messages of MS-03 Referral Management

JSON Schema (draft 2020-12) of every message that MS-03 sends. They are the contract: the outbox, the
projector, the overdue detector and the n8n workflows are written and tested against them.

## Messages

| File | Message | Where it travels |
| --- | --- | --- |
| `referral-submitted.schema.json` | `ReferralSubmitted` | Kafka topic `meditrack.referrals.v1` |
| `referral-received.schema.json` | `ReferralReceived` | Kafka topic `meditrack.referrals.v1` |
| `referral-accepted.schema.json` | `ReferralAccepted` | Kafka topic `meditrack.referrals.v1` |
| `referral-returned.schema.json` | `ReferralReturned` | Kafka topic `meditrack.referrals.v1` |
| `referral-resubmitted.schema.json` | `ReferralResubmitted` | Kafka topic `meditrack.referrals.v1` |
| `referral-closed.schema.json` | `ReferralClosed` | Kafka topic `meditrack.referrals.v1` |
| `receipt-overdue.schema.json` | `ReceiptOverdue` | Kafka topic `meditrack.referrals.v1` and MQTT topic `meditrack/deadlines/escalations/{destination_facility_id}` (QoS 1) |
| `delivery-job.schema.json` | `DeliveryJob` | RabbitMQ queue between the two n8n workflows |

`envelope.schema.json` is the common wrapper (`event_id`, `event_type`, `aggregate_id`, `version`,
`timestamp_utc`, `correlation_id`, `schema_version`, `payload`). `referral-state.schema.json` is the
payload shared by the six events that change a referral.

## Rules

- The Kafka key is the referral id (`aggregate_id`), so the events of one referral keep their order.
- Delivery is at least once. A consumer must ignore an `event_id` it has already handled.
- The payload of the six referral events carries the whole state after the change, so the projector
  builds the read model from the events alone. Only the synthetic patient id appears; the summary and
  the return reason are free text written by staff and are only for the read model. The n8n workflows
  never copy them into a notice.
- `ReceiptOverdue` carries no patient data and no free text, because it also goes out over MQTT.
- The notice of a `DeliveryJob` goes to the physician who sent the referral (`physician_subject`),
  the `sub` that MS-06 expects as `recipient_id`. The idempotency key sent to MS-06 is
  `event_id:recipient_id:notice_type`.
- A change that breaks a consumer raises `schema_version`.
