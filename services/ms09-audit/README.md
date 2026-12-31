# MS-09 Audit

Spring Boot service (Java 21, layered and event-driven) that keeps the **audit trail** of
MediTrack: who did what, to which resource and when. It reads the business events that the other
services publish on Kafka and keeps each one as a row that is never changed or removed. It owns a
PostgreSQL database.

Today it audits the events of MS-03 (topic `meditrack.referrals.v1`): a referral submitted,
received, accepted, returned, resubmitted or closed, and the alert of a receipt that is overdue.
The query API for the auditors comes with MED-381.

## What is kept, and what is not

| Column | Comes from |
| --- | --- |
| `source_event_id` | `event_id` of the envelope; the same event is recorded once |
| `source_service`, `resource_type` | The configuration of the topic (`ms03`, `referral`) |
| `action` | `event_type` in upper case, for example `REFERRAL_RETURNED` |
| `resource_id` | `aggregate_id` of the envelope (the referral id) |
| `actor_subject`, `actor_role` | `actor_subject` and `actor_role` of the payload; `system` / `SYSTEM` when the event has no actor (the overdue alert) |
| `occurred_at` | `timestamp_utc` of the envelope |
| `correlation_id` | `correlation_id` of the envelope, when it is there |

**No clinical data** reaches the trail: the summary, the reason and the patient id of the payload
are never read (LOPDP). The parser only knows the envelope, not the event types of one service, so
a new event type is audited without a change here.

## How it works

- **Append-only, enforced by the database.** A trigger refuses every `UPDATE`, `DELETE` and
  `TRUNCATE` of `audit_records`, and the user of the service has no right to do them. Not even a
  bug in the code can change the trail.
- **Each event once.** The service has its own consumer group (`meditrack-ms09-audit`) and commits
  its position only after the batch is in the database. An event read again after a restart is
  ignored (`ON CONFLICT DO NOTHING` on `source_event_id`).
- **Nothing is lost.** If the database fails, the consumer starts again from the last committed
  position after 5 seconds. A message that cannot be read (not JSON, no envelope) is logged as
  `audit_message_skipped` with its topic, partition and offset, never its content, and skipped.
- **First start.** A new consumer group starts at the beginning of the topic, so it records every
  event the topic still keeps (seven days).

Layers: `consumer` (the entry of the events, it plays the part of a controller) → `service` →
`repository`; `model` depends on no framework. Only the consumer knows Kafka.

## Run

The service needs its PostgreSQL database and Kafka. The simplest way is the local compose, from
the repository root in Git Bash (see [`deploy/compose/README.md`](../../deploy/compose/README.md)):

```bash
export MS09_DB_PASSWORD='<choose one>'
./gradlew :services:ms09-audit:bootJar
docker compose -f deploy/compose/compose.yml up -d --build --wait postgres-ms09 kafka kafka-init ms09
curl http://localhost:8089/actuator/health
```

Expected response: `"status":"UP"`. Then each action on a referral in MS-03 adds a row:

```bash
docker compose -f deploy/compose/compose.yml exec postgres-ms09 \
    psql -U ms09 -d ms09 -c "SELECT occurred_at, action, actor_role, resource_id FROM audit_records ORDER BY occurred_at, id"
```

## Build and test

```bash
./gradlew :services:ms09-audit:build
```

The functional tests use a temporary PostgreSQL and a temporary Kafka (Testcontainers), so Docker
must be running. They cover:

| Test | Checks |
| --- | --- |
| `LayeredArchitectureTest` | Consumer, service and repository only depend downwards; only the consumer knows Kafka |
| `AuditEventParserTest` | An event of MS-03 keeps the actor, the action and the correlation id and nothing clinical; an alert is by `system`; a message without envelope is refused |
| `AuditEventConsumerTest` | Against Kafka and PostgreSQL: the same event read twice is recorded once, and a broken message does not hold back the next ones |
| `AuditSchemaTest` | The database refuses to update, delete or truncate the trail |

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8089` | HTTP port of the service (only `/actuator/health` for now) |
| `DB_URL` | `jdbc:postgresql://localhost:5437/ms09` | Own PostgreSQL database |
| `DB_USERNAME` | `ms09` | Own database user |
| `DB_PASSWORD` | empty | Password of that user; never commit it |
| `KAFKA_BOOTSTRAP_SERVERS` | empty | Kafka; empty = the service starts but records nothing |
| `AUDIT_GROUP_ID` | `meditrack-ms09-audit` | Consumer group of the service |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

The audited topics are listed in `meditrack.audit.sources` of
[`application.yml`](src/main/resources/application.yml). The database has a time budget: 3 seconds
to connect and 5 seconds per statement.
