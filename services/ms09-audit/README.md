# MS-09 Audit

Spring Boot service (Java 21, layered and event-driven) that keeps the **audit trail** of
MediTrack: who did what, to which resource and when. It reads the business events that the other
services publish on Kafka and keeps each one as a row that is never changed or removed, and lets the
auditors read it. It owns a PostgreSQL database and identifies callers with the tokens of the realm
`meditrack` of Keycloak.

Today it audits the events of MS-03 (topic `meditrack.referrals.v1`): a referral submitted,
received, accepted, returned, resubmitted or closed, and the alert of a receipt that is overdue.
It also audits the alerts of MS-05 (topic `meditrack.deadlines.v1`): `DEADLINE_EXCEEDED`, by
`system`, when a referral waits too long to be received or reviewed.

The API is described in [`openapi.yaml`](openapi.yaml).

## API

| Operation | Who may call it |
| --- | --- |
| `GET /api/v1/audit?resourceId=...` | `AUDITOR`, `ADMIN`: every entry about one resource, such as a referral |
| `GET /api/v1/audit?correlationId=...` | `AUDITOR`, `ADMIN`: every entry caused by one request |

Exactly one of the two filters is sent; `page` (from 0) and `size` (1 to 100, default 50) page the
answer. The entries come in **chronological order**, oldest first, because a trail reads like a
story. Any other role answers `403` and a missing token `401`. Each read is logged as
`audit_trail_read` with the subject of the token and the kind of search.

The role `AUDITOR` is a group of the directory with the synthetic users `auditor01` to `auditor04`
(see [`deploy/samba-ad`](../../deploy/samba-ad/README.md)). In the web client they see only the
screen "Audit trail"; the administrator sees it in their menu too.

## What is kept, and what is not

| Column | Comes from |
| --- | --- |
| `source_event_id` | `event_id` of the envelope; the same event is recorded once |
| `source_service`, `resource_type` | The configuration of the topic (`ms03` or `ms05`, `referral`) |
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

Layers: two entries, `controller` (HTTP) and `consumer` (the events), then `service` and
`repository`; `model` depends on no framework. Only the consumer knows Kafka. The write side
(`AuditTrailService`, `AuditRecordRepository`) and the read side (`AuditQueryService`,
`AuditTrailReader`) are separate classes (CQRS): the API can only read.

## Run

The service needs its PostgreSQL database and Kafka. The simplest way is the local compose, from
the repository root in Git Bash (see [`deploy/compose/README.md`](../../deploy/compose/README.md)):

```bash
export MS09_DB_PASSWORD='<choose one>'
./gradlew :services:ms09-audit:bootJar
docker compose -f deploy/compose/compose.yml up -d --build --wait postgres-ms09 kafka kafka-init ms09
curl http://localhost:8089/actuator/health
```

To call the API you need an access token of an auditor issued by Keycloak, so Keycloak must be
running as well (see [`deploy/keycloak/README.md`](../../deploy/keycloak/README.md)).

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
| `AuditApiTest` | An auditor reads the trail of a referral oldest first and page by page; a physician, a supervisor and a patient get 403 and no token 401; the search by correlation id, and a search without exactly one valid filter answers 400 |

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8089` | HTTP port of the service |
| `DB_URL` | `jdbc:postgresql://localhost:5437/ms09` | Own PostgreSQL database |
| `DB_USERNAME` | `ms09` | Own database user |
| `DB_PASSWORD` | empty | Password of that user; never commit it |
| `KAFKA_BOOTSTRAP_SERVERS` | empty | Kafka; empty = the service starts but records nothing |
| `AUDIT_GROUP_ID` | `meditrack-ms09-audit` | Consumer group of the service |
| `KEYCLOAK_JWKS_URI` | `http://localhost:8180/realms/meditrack/protocol/openid-connect/certs` | Public keys of the realm |
| `KEYCLOAK_ISSUER` | `http://localhost:8180/realms/meditrack` | Expected `iss` claim (the realm as the clients see it) |
| `JWT_AUDIENCE` | `meditrack-api` | Value required in the `aud` claim |
| `MEDITRACK_CORS_ALLOWED_ORIGINS` | the local web and desktop clients | Browser origins allowed to call the API |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

The audited topics are listed in `meditrack.audit.sources` of
[`application.yml`](src/main/resources/application.yml). The database has a time budget: 3 seconds
to connect and 5 seconds per statement.
