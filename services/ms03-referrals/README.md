# MS-03 Referral Management

Spring Boot service (Java 21, hexagonal architecture) that owns the life of a **referral**
(derivación): the request of a physician to send a patient to another healthcare facility. A
referral is sent, received, accepted or returned for correction, resubmitted and closed. Every change
is kept in a history that is never erased, and every change is announced to the other services as an
event on Kafka. It owns its database, a PostgreSQL database of its own, and identifies callers with
the tokens of the realm `meditrack` of Keycloak.

> Status: the commands of the life of a referral, the outbox with its relay to Kafka, the detector of
> overdue receipts, and the queries (list, detail with history, search) over a read model in
> OpenSearch are ready.

The API is written **contract first** in [`openapi.yaml`](openapi.yaml) and the messages in
[`events/`](events/README.md) (JSON Schema).

## The life of a referral

```mermaid
stateDiagram-v2
    [*] --> SUBMITTED: POST /referrals (physician)
    SUBMITTED --> RECEIVED: receive (destination coordinator)
    RECEIVED --> ACCEPTED: accept (destination coordinator)
    RECEIVED --> RETURNED: return with a reason (destination coordinator)
    RETURNED --> SUBMITTED: resubmit, version + 1 (any physician of the origin)
    ACCEPTED --> CLOSED: close (origin coordinator)
    CLOSED --> [*]
```

Any other combination answers `409`. The origin facility is the `facility_id` claim of the token,
never a value sent by the client. The destination is checked in MS-02 (it must exist, be active and
offer traumatology); if MS-02 does not answer, nothing is sent and the answer is `503`. A referral
is INTERNAL when both facilities are in the same network and EXTERNAL when they are not; an EXTERNAL
one needs an authorization code.

## Run

The service needs its PostgreSQL database. From the repository root, in Git Bash. Choose your own
password and never commit it:

```bash
export DB_PASSWORD='<choose one>'

docker run -d --name ms03-postgres -p 5435:5432 \
  -e POSTGRES_DB=ms03 -e POSTGRES_USER=ms03 -e POSTGRES_PASSWORD="$DB_PASSWORD" \
  postgres:17-alpine

./gradlew :services:ms03-referrals:bootRun
```

In another terminal:

```bash
curl http://localhost:8083/actuator/health
```

Expected response: `"status":"UP"`. To call the API you need an access token issued by Keycloak
(see `deploy/keycloak/README.md`), and MS-02 must be running to validate the destination. Swagger UI is at `http://localhost:8083/swagger-ui.html`.

Without `KAFKA_BOOTSTRAP_SERVERS` the service works the same, but the events stay in the outbox and
nothing is published. To see them leave, start the broker of the repository (`deploy/compose`) and
set the variable to `localhost:9092`. Without `OPENSEARCH_URL` the commands work and the three
queries answer `503` (`READ_MODEL_UNAVAILABLE`); set it to `http://localhost:9200` (the OpenSearch of
`deploy/compose`) to read referrals.

## Build and test

```bash
./gradlew :services:ms03-referrals:test
```

The tests that start the application use temporary containers (Testcontainers), so Docker must be
running.

| Test | Checks |
| --- | --- |
| `HexagonalArchitectureTest` | The domain and the use cases know no framework; adapters never depend on each other |
| `Referral*Test`, `ReceiptOverdueTest` | The rules of the domain: transitions, who may act, validation, the deadline |
| `SubmitReferralServiceTest`, `ReviewReferralServiceTest`, `ResubmitReferralServiceTest` | The use cases, with fakes |
| `OutboxRelayServiceTest` | The relay: marks published, backoff 5 s to 15 min, gives up at the 10th attempt |
| `ResilientEventPublisherTest` | The circuit breaker of Kafka opens and the relay waits |
| `ResilientFacilityCatalogTest` | The retry and the circuit breaker in front of MS-02 |
| `ReferralsSchemaTest`, `JdbcReferralRepositoryTest`, `TransactionalUnitOfWorkTest` | The three migrations, the constraints, the referral and its event written together or not at all |
| `OutboxRelayStoreTest` | The oldest event of each referral goes first; only one task relays at a time |
| `ReferralQueriesTest` | What a patient never reads (summary, reasons); a referral outside the scope does not exist; requests that are refused |
| `ReadModelTest` | Against a real OpenSearch: a duplicate or a late event changes nothing; each role sees only its scope; paging, status filter, plain text search |
| `ReferralProjectorTest` | Against a real Kafka and OpenSearch: the read model is filled from the topic, an unreadable message does not hold it back, a rebuild switches the alias |
| `ReferralQueryEndpointTest`, `ReadModelUnavailableEndpointTest` | A command becomes visible through the API to each role only in its scope; bad parameters are `400`; no OpenSearch is `503` |
| `OverdueAlertsTest` | One alert per referral and version; the message has exactly the fields of the contract |
| `KafkaEventPublisherTest` | An event arrives in a real Kafka with the referral id as key |
| `SubmitReferralEndpointTest`, `ReferralLifeEndpointTest`, `CatalogCircuitBreakerEndpointTest` | The API end to end |
| `TokenValidationTest`, `CorsTest`, `HealthEndpointTest` | Token checks, allowed origins, health |

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8083` | HTTP port of the service |
| `DB_URL` | `jdbc:postgresql://localhost:5435/ms03` | Own PostgreSQL database |
| `DB_USERNAME` | `ms03` | Own database user |
| `DB_PASSWORD` | empty | Password of that user; never commit it |
| `KEYCLOAK_JWKS_URI` | `http://localhost:8180/realms/meditrack/protocol/openid-connect/certs` | Public keys of the realm |
| `KEYCLOAK_ISSUER` | `http://localhost:8180/realms/meditrack` | Expected `iss` claim (the realm as the clients see it) |
| `JWT_AUDIENCE` | `meditrack-api` | Value required in the `aud` claim |
| `MS02_BASE_URL` | `http://localhost:8082` | Catalog of facilities (the internal load balancer in AWS) |
| `KAFKA_BOOTSTRAP_SERVERS` | empty | Kafka of the broker host, for example `broker.meditrack.local:9092`. Empty: events wait in the outbox |
| `OPENSEARCH_URL` | empty | OpenSearch of the broker host, for example `http://broker.meditrack.local:9200`. Empty: the queries answer `503` and the projector does not run |
| `READ_MODEL_REBUILD` | `false` | `true` builds the read model again from the whole topic at the next start (see below) |
| `RECEIPT_OVERDUE_ENABLED` | `true` | `false` turns off the overdue detector, once MS-05 raises the alerts (see below) |
| `RECEIPT_WINDOW` | `24h` | Time a referral can wait to be received before its overdue alert; QA uses `2m` |
| `API_DOCS_ENABLED` | `true` | Publishes Swagger UI and the OpenAPI document |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

Time budgets: 3 seconds to connect to the database and 5 per statement; 2 seconds to connect to MS-02
and 3 to read; 5 seconds for Kafka to confirm an event. Past a budget the call fails fast and the
user gets `503`, or the event waits for the next attempt.

## Events and the outbox

Every command writes its event in the table `outbox_events` **in the same transaction** as the change
(Transactional Outbox), so an event exists if and only if the change was committed. A relay then
publishes the events to the Kafka topic `meditrack.referrals.v1`:

- The key is the referral id, so the events of one referral keep their order. The relay also offers
  only the oldest pending event of each referral, so a later one never overtakes it.
- The producer waits for all the replicas (`acks=all`) and is idempotent. Delivery is **at least
  once**: a consumer ignores an `event_id` it already handled.
- A failed publication is retried with an exponential backoff, 5 s, 10 s, 20 s and so on up to 15
  minutes, and is given up after 10 attempts (the event stays in the table with the reason).
- A circuit breaker (Resilience4j) wraps Kafka: after 10 sends, if half failed or were slow, Kafka
  is not called for 30 seconds and the events wait without spending attempts.
- Several tasks can run at the same time: a lock of PostgreSQL lets only one relay each round.

The seven messages are described in [`events/`](events/README.md): `ReferralSubmitted`,
`ReferralReceived`, `ReferralAccepted`, `ReferralReturned`, `ReferralResubmitted`, `ReferralClosed`
and `ReceiptOverdue`.

### Overdue receipts

Every minute a detector looks for referrals that are still `SUBMITTED` after `RECEIPT_WINDOW`
(24 hours; 2 minutes in QA so it can be shown). For each one it writes a row in `overdue_alerts`
and a `ReceiptOverdue` event in the outbox, in one transaction. The primary key (referral and
version) makes an alert happen once per version: running the detector again, or from two tasks,
raises nothing twice. A resubmission starts a new deadline and can raise a new alert. The event
carries no patient data and no free text, only the ids, the deadline and the hours overdue. The
deadline that the API shows stays 24 hours; QA only shortens the moment of the alert.

The SRS gives this detector to MS-03 only "until MS-05 exists". MS-05 Tracking and Deadlines now
raises a `DeadlineExceeded` for every waiting stage (72 hours by default), so
`RECEIPT_OVERDUE_ENABLED=false` turns this one off, and n8n turns that alert into the notice of the
physician. It is off wherever MS-05 runs (the local compose and the tests of the pipeline), so the
physician never gets the warning twice. The default stays on for an environment without MS-05
(`automation/n8n/run-local.sh`, and AWS until MS-05 is deployed there).

## Queries and the read model

MS-03 separates commands from queries (CQRS). The commands write PostgreSQL and the outbox. The
queries never read those tables: they read a **read model in OpenSearch**, one document per
referral with its history inside, which a **projector** builds from the events of Kafka. The
document keeps the same ids as the events and never a name: the patient is the synthetic id.

- **Projector.** A consumer group reads `meditrack.referrals.v1` and applies each event to the
  document with one scripted update that OpenSearch runs on the document. The script adds one line
  to the history for each `event_id` and replaces the state only if the event is newer than the
  stored one, so a duplicate (Kafka is at-least-once) or an old event changes nothing. The order is
  the moment of the event, not the version, because the version only counts the submissions. The
  position is committed after OpenSearch accepted the batch. A message that cannot be read is
  logged by partition and offset and skipped, so it does not hold back the ones behind it.
- **Eventual consistency.** A change is visible after the relay (up to 2 s), the projector and the
  refresh of OpenSearch (1 s). Usually a few seconds.
- **Scope.** The server adds the filter of the role to every query, from the token and never from a
  parameter: a physician reads the referrals they sent, an originating coordinator those of their
  facility as origin, a receiving coordinator those of their facility as destination, a patient
  those of their `patient_id`. Admins and supervisors have no access. One referral outside the
  scope answers `404`, so its existence is not revealed. A patient never reads the summary or the
  reasons of the history.
- **Search.** `q` (at most 100 characters) goes into a `multi_match` query as plain text, never as
  a query language, so `status:CLOSED OR *` is only text. Ids ignore the case; the summary is
  searched by words, for staff only. The filters `status`, `facilityId`, `from` and `to` can only
  narrow what the role already sees. Pages of up to 100, and no deeper than the first 10,000.
- **Circuit breaker.** After 10 reads, if half failed or were slow, OpenSearch is not asked for 30
  seconds and the queries answer `503` at once. The commands do not depend on it.
- **Rebuild.** The read model can always be rebuilt from the topic: start the service once with
  `READ_MODEL_REBUILD=true`. The projector creates a new index, reads the whole topic into it, moves
  the alias `referrals` to it in one step and deletes the old index; then it follows the topic.
  Set it back to `false` afterwards. It can only rebuild what the topic still keeps (7 days).
- **Index.** The definition is in `src/main/resources/opensearch/referrals-index.json`; the mapping is
  strict, so a field that is not in it is refused.

## Architecture

MS-03 uses a hexagonal architecture because it has real business rules (the life of a referral)
that must not depend on the framework, the database or Kafka. Base package:
`ec.edu.uce.meditrack.referrals`.

| Package | Responsibility |
| --- | --- |
| `domain` | The referral, its statuses, transitions and who may act. Plain Java |
| `application` | The use cases: send, review, resubmit, relay the outbox, raise overdue alerts |
| `ports.in` | What the world can ask of the service |
| `ports.out` | What the service needs: repository, catalog, outbox, publisher, alerts, unit of work |
| `adapters.web` | REST controllers and problem details |
| `adapters.persistence` | PostgreSQL with `JdbcClient`: referrals, history, outbox, alerts |
| `adapters.catalog` | The call to MS-02, with timeouts, one retry and a circuit breaker |
| `adapters.messaging` | The publisher to Kafka, with a circuit breaker |
| `query` | The query side: who may read what, the read store port, the use case. Plain Java |
| `adapters.readmodel` | OpenSearch (reads and writes), the projector from Kafka and the circuit breaker of the reads |
| `adapters.scheduling` | The timers of the relay and of the detector |
| `adapters.security` | Token validation and allowed origins |
| `resilience` | The agreed values of every circuit breaker |

`HexagonalArchitectureTest` fails the build if the domain, the use cases or the ports depend on a
framework or an adapter, or if an adapter depends on another adapter.

## API

Every operation needs `Authorization: Bearer <token>` with a token of Keycloak, the only issuer since
US-57 (the old tokens of MS-01 are refused). Errors are problem details (RFC 9457). The commands
answer with the complete new state of the referral, history included, taken from what the command
stored (the read model can be a moment behind).

| Operation | Who |
| --- | --- |
| `POST /api/v1/referrals` | ORIGINATING_PHYSICIAN |
| `POST /api/v1/referrals/{id}/receive` | RECEIVING_COORDINATOR |
| `POST /api/v1/referrals/{id}/accept` | RECEIVING_COORDINATOR |
| `POST /api/v1/referrals/{id}/return` (body: reason) | RECEIVING_COORDINATOR |
| `POST /api/v1/referrals/{id}/resubmit` | ORIGINATING_PHYSICIAN |
| `POST /api/v1/referrals/{id}/close` | ORIGINATING_COORDINATOR |
| `GET /api/v1/referrals` (`status`, `page`, `size`) | Physician, the two coordinators, patient |
| `GET /api/v1/referrals/search` (`q`, `status`, `facilityId`, `from`, `to`, `page`, `size`) | Physician, the two coordinators, patient |
| `GET /api/v1/referrals/{id}` (with its history) | Physician, the two coordinators, patient |

The full description is in [`openapi.yaml`](openapi.yaml). A Postman collection with these requests
is in `tests/postman`.
