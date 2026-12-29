# MS-06 Notifications

Spring Boot service (Java 21, layered architecture) for the notification inbox of MediTrack. It owns
its database, a table of Amazon DynamoDB, and identifies callers with the tokens of Keycloak (realm `meditrack`).

> Status: the table, the validation of Keycloak tokens, the inbox and the creation of notices by
> automations are ready.

## Run

The service needs its table. From the repository root, in Git Bash:

```bash
docker compose -f deploy/compose/compose.yml up -d --wait dynamodb-local

DYNAMODB_ENDPOINT=http://localhost:8000 \
NOTICES_CREATE_TABLE=true \
./gradlew :services:ms06-notifications:bootRun
```

In another terminal:

```bash
curl http://localhost:8086/actuator/health
```

Expected response: `"status":"UP"`. It reports `DOWN` when the table cannot be reached or is not
active.

## Build and test

```bash
./gradlew :services:ms06-notifications:build
```

The tests that start the application use a temporary DynamoDB Local, so Docker must be running.

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8086` | HTTP port of the service |
| `NOTICES_TABLE` | `meditrack_notifications` | DynamoDB table |
| `AWS_REGION` | `us-east-1` | Region of the table |
| `DYNAMODB_ENDPOINT` | empty | Address of DynamoDB Local; empty in AWS |
| `NOTICES_CREATE_TABLE` | `false` | Creates the table when it is missing; only for DynamoDB Local |
| `KEYCLOAK_JWKS_URI` | `http://localhost:8180/realms/meditrack/protocol/openid-connect/certs` | Public keys of the realm |
| `KEYCLOAK_ISSUER` | `http://localhost:8180/realms/meditrack` | Expected `iss` claim |
| `JWT_AUDIENCE` | `meditrack-api` | Value required in the `aud` claim |
| `API_DOCS_ENABLED` | `true` | Publishes Swagger UI and the OpenAPI document |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

In AWS no access key is configured: the SDK takes temporary credentials from the role of the EC2
instance (`LabInstanceProfile`).

Every DynamoDB call has a limit of 2 seconds per attempt and 5 seconds in total, retries included.

## Data model

One table, `meditrack_notifications`, with on-demand capacity:

| Key | Content |
| --- | --- |
| `recipient_id` (partition) | Subject (`sub`) of the access token of the recipient |
| `item_key` (sort) | `notice#<id>` for a notice, `dedupe#<key>` for a duplicate guard |

All the notices of a person are in the same partition, so the inbox is read with one query. The
notice identifier is a UUID version 7 (RFC 9562), whose first bits are the creation time, so the
newest notices come first. A duplicate guard is written in the same transaction as its notice, so a
repeated request never creates a second notice.

| Item | Attributes |
| --- | --- |
| Notice `notice#<id>` | `type`, `title`, `message`, `created_at`, `read_at` (once read) |
| Guard `dedupe#<Idempotency-Key>` | `notice_id`, `fingerprint` (SHA-256 of the request), `created_at` |

The table is created by `NoticeTable` in DynamoDB Local and by the Terraform module
`infra/terraform/modules/notifications-table` in AWS. Both define the same keys.

## Architecture

MS-06 uses a layered architecture. It is a small service centred on its data, with one database and
little business logic, so layers are enough and easy to follow. MS-01, which depends on several
external systems and holds security rules, uses a hexagonal architecture.

Base package: `ec.edu.uce.meditrack.notifications`.

| Package | Layer | Responsibility |
| --- | --- | --- |
| `controller` | Presentation | REST endpoints |
| `service` | Business | Rules of the notices |
| `repository` | Data access | DynamoDB storage, its circuit breaker and the health of the table |
| `model` | Shared | Data of the notices, plain Java |
| `config` | Configuration | HTTP security, token validation, the DynamoDB client and the circuit breakers |

The allowed direction is `controller`, then `service`, then `repository`; no layer skips one or
calls upwards. `LayeredArchitectureTest` fails the build
when a rule is broken.

## API

Every operation needs `Authorization: Bearer <token>` with an access token of Keycloak.

### Inbox (people)

The recipient is the `sub` claim of the token: no request can name another person.

| Method and path | Description |
| --- | --- |
| `GET /api/v1/notifications?limit=20&cursor=<id>` | My notices, newest first. `limit` goes from 1 to 100 |
| `PATCH /api/v1/notifications/{id}/read` | Marks one of my notices as read; the first date is kept |

```json
{
  "items": [
    {"id": "<uuid>", "type": "WELCOME", "title": "Welcome", "message": "Your account is ready",
     "created_at": "2026-11-29T12:00:00Z", "read_at": null}
  ],
  "next_cursor": null
}
```

Send `next_cursor` as `cursor` to get the following page; `null` means there is none.

| Status | Meaning |
| --- | --- |
| `400` | `limit` or `cursor` is wrong |
| `401` | Missing or invalid token |
| `403` | Token without a MediTrack role, such as a service token |
| `404` | The caller has no notice with that identifier, also when it belongs to someone else |
| `503` | The database cannot answer |

### Creation of notices (automations)

`POST /internal/v1/notices` is used by n8n with a Keycloak service token that carries the scope
`notifications:create` (client `meditrack-n8n`, grant `client_credentials`). This path is meant for calls
inside the network and must not be published through the API Gateway.

```bash
curl -s http://localhost:8086/internal/v1/notices   -H "Authorization: Bearer $SERVICE_TOKEN"   -H "Idempotency-Key: welcome:<recipient_id>"   -H "Content-Type: application/json"   -d '{"recipient_id":"<sub of the patient>","type":"WELCOME","title":"Welcome to MediTrack",
       "message":"Your account is active. You can now sign in."}'
```

| Field | Rule |
| --- | --- |
| Header `Idempotency-Key` | Required; letters, digits and `:._-`, at most 128 characters; unique per recipient |
| `recipient_id` | Required; the `sub` of the access token of the recipient |
| `type` | Required; capital letters, digits or `_`, at most 32, for example `WELCOME` |
| `title` | Required; at most 120 characters |
| `message` | Required; at most 2000 characters |

The answer is `201` with the notice and its `recipient_id`. Repeating the request with the same key
and content returns the same notice, writes nothing and adds the header `Idempotent-Replayed: true`.
This makes retries safe: n8n can repeat a request after a timeout without creating a duplicate.

| Status | Meaning |
| --- | --- |
| `400` | Missing or invalid `Idempotency-Key`, or an invalid field |
| `401` | Missing or invalid token |
| `403` | Token without `notifications:create`, such as the token of a person |
| `422` | The key was already used with a different content |
| `503` | The database cannot answer; the request can be repeated with the same key |

Errors are problem details (RFC 9457). Swagger UI is at `http://localhost:8086/swagger-ui.html`;
press **Authorize** and paste a token.

## Security

`/actuator/health` and its probes are public. Paths under `/api` need an access token issued by Keycloak
in the header `Authorization: Bearer <token>` that belongs to a person with a MediTrack role: a
service token answers `403`. `POST /internal/v1/notices` needs a token with the scope
`notifications:create`: the token of a person answers `403`. Every other path is denied.

MS-06 checks each token itself, with no call to Keycloak per request. Keycloak is the only issuer:
the old tokens of MS-01 are refused (US-57).

| Check | A token fails when |
| --- | --- |
| Signature | It was not signed with a key published by the realm, or it was changed after signing |
| Algorithm | It is not RS256 |
| `iss` | It was not issued by the realm (`KEYCLOAK_ISSUER`) |
| `aud` | It is not meant for `meditrack-api` |
| `exp`, `nbf` | It expired or is not valid yet (one minute of clock tolerance) |

A missing or invalid token answers `401`. The keys are downloaded from `KEYCLOAK_JWKS_URI` with 2 s
to connect and 3 s to read, kept in memory and downloaded again when a token names an unknown key.
If Keycloak cannot be reached and the keys are not in memory, requests are refused.

The `roles` claim becomes the Spring roles (`ROLE_ADMIN`, `ROLE_PATIENT`, ...), the `scope` claim
becomes authorities (`SCOPE_notifications:create`) and the `sub` claim identifies the caller.

## Circuit breaker

When DynamoDB or Keycloak is down, every request would wait for its timeout before failing. A circuit
breaker ([Resilience4j](https://resilience4j.readme.io/docs/circuitbreaker)) counts the recent
failures and, past a limit, stops calling the dependency for a while: requests fail at once and the
dependency gets time to recover. The values and the behaviour are the same as in MS-01.

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN: 50 % of the last 10 calls failed or took more than 2 s
    OPEN --> HALF_OPEN: after 30 s
    HALF_OPEN --> CLOSED: the 3 test calls succeed
    HALF_OPEN --> OPEN: the test calls fail
```

The breaker of DynamoDB is a **decorator of the repository**: `NoticeRepository` is an interface,
`DynamoDbNoticeRepository` talks to DynamoDB and `ResilientNoticeRepository` wraps it with the same
interface, so `NoticeService` does not change. The breaker of the keys is an interceptor of the HTTP
client that downloads them. The controllers, the service and the model never depend on Resilience4j
(`LayeredArchitectureTest` checks it).

```mermaid
flowchart LR
    Service[NoticeService] --> NR[NoticeRepository]
    NR -.-> RNR[ResilientNoticeRepository<br/>breaker: notice-store] --> DNR[DynamoDbNoticeRepository] --> DDB[(DynamoDB)]
    Decoder[JwtDecoder] --> Cache{Key in memory?}
    Cache -- yes --> OK[Token checked locally]
    Cache -- no --> CBI[CircuitBreakerInterceptor<br/>breaker: keycloak-keys] --> KC[(Keycloak keys)]
```

| Breaker | Protects | Counts as failure | Not counted | While open |
| --- | --- | --- | --- | --- |
| `notice-store` | Every read and write of the notices | DynamoDB unreachable, failing or slow | No such notice, idempotency key already used | `503` at once, DynamoDB is not called; the request can be repeated with the same key |
| `keycloak-keys` | Download of the public keys of the realm | No answer, timeout or `5xx` from Keycloak | `4xx` (a wrong address is a configuration error) | Keycloak is not contacted; tokens signed with keys already in memory keep working |

There is no retry in these breakers: the AWS SDK already retries each DynamoDB call within its
5 seconds, the notice writes are idempotent through their conditional write, and the next request
that needs the keys tries the download again.

The values can be changed without rebuilding:

| Setting | Value | Meaning |
| --- | --- | --- |
| `meditrack.resilience.circuit-breaker.sliding-window-size` | `10` | Calls evaluated; it never opens before this many |
| `...failure-rate-threshold` | `50` | Percentage of failed or slow calls that opens it |
| `...wait-in-open-state` | `30s` | Time open before the test calls |
| `...calls-in-half-open-state` | `3` | Test calls |
| `...slow-call-threshold` | `2s` | A call longer than this counts as slow |

### State of the breakers

`GET /actuator/health/resilience` shows each breaker with its state, failure rate (`-1` until the
window is full) and calls. It needs no token.

```json
{"status": "UNKNOWN", "components": {"circuitBreakers": {"status": "UNKNOWN", "details": {
  "keycloak-keys": {"state": "CLOSED", "failureRate": -1.0, "bufferedCalls": 0, "failedCalls": 0},
  "notice-store": {"state": "OPEN", "failureRate": 100.0, "bufferedCalls": 10, "failedCalls": 10}}}}}
```

A breaker that is not closed is reported as `UNKNOWN`, never `DOWN`, so `/actuator/health`, which
the load balancer and the Docker health check read, keeps answering for the breakers. The table
itself is still checked there: when DynamoDB cannot be reached, `/actuator/health` is `DOWN`.

- Local: `curl http://localhost:8086/actuator/health/resilience`
- QA: nginx blocks `/actuator/` from the internet, so it is read from the host (AWS Systems Manager
  session): `sudo docker exec $(sudo docker ps -qf name=ms06) wget -qO- http://127.0.0.1:8086/actuator/health/resilience`
