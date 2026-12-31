# MS-01 Identity and Access

Spring Boot service (Java 21, hexagonal architecture) for the self-registration of patients in
Active Directory over LDAPS, the verification of their email and the events for n8n
(transactional outbox).

> Status: since US-57 the sign-in, the access tokens, the public keys and the service tokens belong
> to Keycloak, federated with the same Active Directory. MS-01 keeps only the patient registration.

## Run

The service needs its database. From the repository root, in Git Bash:

```bash
export MS01_DB_PASSWORD='choose-a-local-password'
docker compose -f deploy/compose/compose.yml up -d --wait postgres-ms01

DB_PASSWORD="$MS01_DB_PASSWORD" \
./gradlew :services:ms01-identity:bootRun
```

In another terminal:

```bash
curl http://localhost:8081/actuator/health
```

Expected response: `"status":"UP"`, which includes the state of the database. The directory is contacted only when somebody registers, so the service also starts without it.

## Forgotten passwords

**Database password (`MS01_DB_PASSWORD`).** PostgreSQL stores this password inside its volume the
first time the database starts, so changing the variable alone does not work. To choose a new one,
recreate the volume. The database is rebuilt from the migrations; the patients registered locally
are lost, but their directory accounts stay. In Git Bash, from the repository root:

```bash
docker compose -f deploy/compose/compose.yml stop postgres-ms01
docker compose -f deploy/compose/compose.yml rm -sf postgres-ms01
docker volume rm meditrack_postgres-ms01-data

export MS01_DB_PASSWORD='choose-a-new-local-password'
docker compose -f deploy/compose/compose.yml up -d --wait postgres-ms01
```

Then start the service again as shown above. Do not capture the `export` line in screenshots.

**Password of a synthetic user (for example `physician01`).** It is generated on the first start of
the directory and kept in the `samba-data` volume; see `deploy/samba-ad/README.md`. Read it in a
terminal you can close afterwards, and never capture its output in screenshots, issues or logs.


## Register a patient with the local directory

Start the database and the Samba controller, export the certificate of its authority and run the
service with the password of the registration account. In Git Bash, from the repository root:

```bash
export MS01_DB_PASSWORD='choose-a-local-password'
docker compose -f deploy/compose/compose.yml up -d --wait
MSYS_NO_PATHCONV=1 docker compose -f deploy/compose/compose.yml cp \
  samba-ad:/var/lib/samba/private/tls/ca.crt ./meditrack-local-ca.crt

read -rsp 'Password of svc-register: ' LDAP_REGISTRAR_PASSWORD; echo
export LDAP_REGISTRAR_PASSWORD
DB_PASSWORD="$MS01_DB_PASSWORD" \
LDAP_CA_CERTIFICATE="$(pwd -W)/meditrack-local-ca.crt" \
./gradlew :services:ms01-identity:bootRun
```

The password of `svc-register` is generated inside the container; see `deploy/samba-ad/README.md`.
Then register a patient as shown in "Patient registration". The patient signs in with Keycloak
(`deploy/keycloak/README.md`), never with MS-01.

## API

| Method and path | Access | Description |
| --- | --- | --- |
| `POST /api/v1/auth/register` | Public | Creates a patient account and its profile in MS-11 (see Patient registration) |
| `GET /api/v1/auth/verify?token=...` | Public | Link of the verification email; activates the account |
| `GET /actuator/health` | Public | State of the service |
| `GET /actuator/health/resilience` | Public | State of the circuit breakers |
| `GET /swagger-ui.html` | Public | Swagger UI |
| `GET /v3/api-docs` | Public | OpenAPI description |

The old paths `/api/v1/auth/login`, `/refresh`, `/logout`, `/token` and `/.well-known/jwks.json`
were removed in US-57 and answer `401` like any other path that is not open.

Each response has an `X-Correlation-Id` header. The same value appears in the log lines of the
request, and a value sent by the caller is reused. Logs are one JSON object per line and never
contain a password or a verification token.

## Patient registration

A patient creates an account with a user name, a password, an email address and the data of the
administrative profile: names, identity card (10 digits), birth date, sex and the health center they
attend (a facility of the public catalog of MS-02). Only the `PATIENT` role can be obtained this way:
staff accounts are created by an administrator in Active Directory.

The registration touches three systems that have no shared transaction: Active Directory, MS-11 and
the database of MS-01. MS-01 coordinates them as an **orchestrated saga** (US-63): it runs the steps
in order and, when one fails, undoes the steps already done in reverse order (compensations).

```text
POST /api/v1/auth/register  {"username", "password", "email", "given_name", "family_name",
                             "national_id", "birth_date", "sex", "home_facility_id"}
  1. MS-01 creates the user in OU=Patients over LDAPS, signed in as svc-register:
     disabled, with its email, its patient_id (employeeNumber) and membership of
     the PATIENT group; a refused password or a failed step leaves nothing (with
     no answer in time, the registration is left to the cleanup, see below)
  2. MS-01 creates the profile in MS-11: PUT /internal/v1/patients/{patient_id} with
     MS11_INTERNAL_TOKEN (idempotent, so it is retried; see Circuit breaker)
     - identity card already registered -> the directory user is deleted -> 409
     - MS-11 unreachable or failing     -> the directory user is deleted, and the
       registration is left to the cleanup (see below) -> 503
  3. One PostgreSQL transaction: pending row with the objectGUID, patient_id, user name,
     email and SHA-256 of the verification token + outbox event PatientRegistered
     (if it fails, the profile in MS-11 and then the directory user are deleted)
  4. The outbox relay sends PatientRegistered to the n8n webhook, which emails the link
GET /api/v1/auth/verify?token=...
  5. The directory user is enabled, then the link is marked as used and the event
     PatientActivated is stored in the outbox (if the directory fails, the link
     stays valid and can be opened again)
  6. n8n sends the welcome email and creates the welcome notice in MS-06
From step 5 on, Keycloak can sign the patient in: the directory account is enabled
```

**Timeout compensation.** A registration whose link expires without being opened is undone by a
scheduled job every 15 minutes (`REGISTRATION_CLEANUP_INTERVAL`), 50 at a time, in this order: the
profile in MS-11, the directory user, then the pending row. The row goes last, so a step that fails
is tried again in the next round. An expired link can no longer activate the account, so the job
never races with a verification. Verified patients and the synthetic users are never touched: they
have no pending row, and the job deletes only inside OU=Patients.

**Unknown outcomes.** A call that gets no answer in time does not say whether it was done: a slow
directory may create or delete the account, and MS-11 may create the profile, after MS-01 stopped
waiting. In those cases MS-01 stores the registration already expired, with no email and a link that
is never sent, and the cleanup repeats the compensations in its next round. Both removals can be
repeated safely (MS-11 answers `204` for a missing profile, and a missing directory user counts as
removed). The cleanup deletes a directory user only if its `employeeNumber` is the patient id of that
registration, so a failed attempt with the name of another person, such as a synthetic user, never
removes their account. Until then the user name stays taken; the identity card may too.

Every step and every compensation writes one log line with `event=registration_saga`, `saga_step`,
`patientId` and the `correlation_id` of the request, which MS-01 also sends to MS-11 in
`X-Correlation-Id`, so one registration can be followed across both services.

```bash
curl -s http://localhost:8081/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"patient.demo1","password":"<a password>","email":"you+demo1@example.com",
       "given_name":"Ana","family_name":"Torres","national_id":"1712345678",
       "birth_date":"1990-03-14","sex":"FEMALE","home_facility_id":"center-a"}'
```

```json
{"username": "patient.demo1", "status": "PENDING_VERIFICATION",
 "message": "Check your email to activate the account"}
```

| Status | Meaning |
| --- | --- |
| `201` | Registered; the verification email is on its way |
| `400` | Invalid field, or a password refused by the password policy of Active Directory |
| `409` | Username not available (MediTrack or directory account), or identity card already registered |
| `503` | The directory, MS-11 or the database cannot answer, or `LDAP_REGISTRAR_PASSWORD` is not set; nothing is left behind |

The verification link works once and expires after 24 hours (`link-lifetime`). Only the SHA-256 of
its token is stored, and the link is erased from the outbox once the event is delivered. The page of
the link sends `Referrer-Policy: no-referrer` and `Cache-Control: no-store`. The password goes only to
Active Directory, inside TLS; it is never stored or logged.

### Transactional Outbox, Retry and Timeout

The events are written in the same transaction as the change (`outbox_events`), so an event exists if
and only if its change exists, and a failure of n8n never loses a registration. The relay runs every
5 seconds and posts each pending event as JSON to `N8N_WEBHOOK_URL`, with the header
`X-MediTrack-Webhook-Token` and the event identifier in `X-MediTrack-Event-Id`:

```json
{"event_id": "<uuid>", "event_type": "PatientRegistered", "occurred_at": "2026-11-30T03:00:00Z",
 "data": {"account_id": "<uuid>", "username": "patient.demo1", "email": "you+demo1@example.com",
          "verification_url": "http://localhost:8081/api/v1/auth/verify?token=<token>",
          "expires_at": "2026-12-01T03:00:00Z"}}
```

| Pattern | Setting |
| --- | --- |
| Timeout | 2 s to connect and 5 s to answer per delivery |
| Retry | Any answer other than 2xx, or no answer, retries after 5 s, 10 s, 20 s ... up to 15 minutes |
| Circuit breaker | While n8n is known to be down the events wait without spending attempts (see Circuit breaker) |
| Give up | After 10 attempts the event is marked `FAILED` and kept for inspection |
| At least once | A delivery can repeat; n8n drops repetitions with `event_id` |

`PatientActivated` carries `account_id` (the `objectGUID` of the directory account, used as
`recipient_id` in MS-06), `username` and `email`.

## Build and test

```bash
./gradlew :services:ms01-identity:build
```

The tests that start the application use a temporary PostgreSQL, so Docker must be running.
`RegistrationFlowIntegrationTest` also builds a temporary domain controller from `deploy/samba-ad`,
which takes a few minutes; it is skipped when Docker is not running. It answers for MS-11 with a
small local HTTP server and checks both ends of the saga: the profile is created with the token,
and when MS-11 fails the directory user is deleted and no row or event is left. The tests without Docker run
with `./gradlew :services:ms01-identity:unitTest`.

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8081` | HTTP port of the service |
| `DB_URL` | `jdbc:postgresql://localhost:5433/ms01` | PostgreSQL database |
| `DB_USERNAME` | `ms01` | User of the database |
| `DB_PASSWORD` | empty | Password of the database |
| `FLYWAY_LOCATIONS` | `classpath:db/migration` | Folders of the Flyway migrations |
| `LDAP_URL` | `ldaps://localhost:636` | Domain controller; only `ldaps` is accepted |
| `LDAP_DOMAIN` | `meditrack.local` | Domain appended to the name of the registration account |
| `LDAP_BASE_DN` | `OU=MediTrack,DC=meditrack,DC=local` | Branch that holds the MediTrack accounts |
| `LDAP_CA_CERTIFICATE` | empty | PEM file of the directory certificate authority; when empty only public authorities are trusted |
| `LDAP_REGISTRAR_USERNAME` | `svc-register` | Service account that registers patients |
| `LDAP_REGISTRAR_PASSWORD` | empty | Its password, from a secret; empty answers `503` to registrations |
| `LDAP_PATIENTS_OU` | `OU=Patients,OU=MediTrack,DC=meditrack,DC=local` | Unit where patient accounts are created |
| `REGISTRATION_VERIFICATION_URL` | `http://localhost:8081/api/v1/auth/verify` | Address of the link sent by email |
| `N8N_WEBHOOK_URL` | empty | n8n webhook of the outbox events; empty keeps them waiting |
| `N8N_WEBHOOK_TOKEN` | empty | Shared secret sent to the webhook, from a secret |
| `MS11_URL` | `http://localhost:8091` | MS-11 Patient Registry, step 2 of the registration |
| `MS11_INTERNAL_TOKEN` | empty | Token shared with MS-11 for its internal route, from a secret; empty makes MS-11 refuse every registration (`503`) |
| `REGISTRATION_CLEANUP_INTERVAL` | `15m` | How often the expired registrations are undone |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |
| `API_DOCS_ENABLED` | `true` | Publishes Swagger UI and the OpenAPI description |

Spring Boot does not read `.env` files by itself: export the variables in the shell or pass them through Docker Compose.

## Data model

Flyway creates the schema when the service starts (`db/migration`). No credential of a person is
stored, and the role and the patient id live in Active Directory.

| Table | Content |
| --- | --- |
| `email_verifications` | One row per registered patient: account id, patient id, user name (unique), email, SHA-256 of its link token, expiry and use |
| `outbox_events` | Transactional outbox: events for n8n, their status, attempts and next attempt |

The account id is the `objectGUID` of the directory account, the same value that Keycloak puts in
the `sub` claim of the tokens, so the notices that n8n creates in MS-06 reach the patient's inbox.
A patient is pending until `verified_at` is set by the link.

Migration `V5` (US-57) moved the registration to this one table: it copied the user name and the
`objectGUID` of the pending patients, so the links already sent keep working, and dropped the tables
of the old sign-in (`app_accounts`, `role_assignments`, `facility_scopes`, `patient_links`,
`refresh_tokens`, `service_clients`). V1 to V4 are not changed, because Flyway checks their
checksums. Migration `V6` (US-63) adds `patient_id`, so the cleanup job knows which profile of MS-11
to remove; rows from before the saga have none and have no profile to remove.

## Circuit breaker

When a dependency is down, every request would wait for its timeout before failing. A circuit
breaker ([Resilience4j](https://resilience4j.readme.io/docs/circuitbreaker)) counts the recent
failures and, past a limit, stops calling the dependency for a while: requests fail at once and the
dependency gets time to recover.

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN: 50 % of the last 10 calls failed or took more than 2 s
    OPEN --> HALF_OPEN: after 30 s
    HALF_OPEN --> CLOSED: the 3 test calls succeed
    HALF_OPEN --> OPEN: the test calls fail
```

| State | What happens |
| --- | --- |
| `CLOSED` | Normal: every call reaches the dependency and its result is counted |
| `OPEN` | No call reaches the dependency; the request fails at once |
| `HALF_OPEN` | 3 test calls are let through to decide whether it closes again |

Each breaker is a **decorator of a port**: it implements the same interface as the adapter and wraps
it, so the use cases do not change and the core never depends on Resilience4j
(`HexagonalArchitectureTest` checks it).

```mermaid
flowchart LR
    Register[RegisterPatientService] --> PP[DirectoryProvisioningPort]
    PP -.-> RPP[ResilientProvisioningPort<br/>breaker: directory-provisioning] --> LPA[LdapProvisioningAdapter] --> AD
    Register --> PRP[PatientRegistryPort]
    PRP -.-> RPR[ResilientPatientRegistry<br/>breaker: patient-registry + retry] --> REST[RestPatientRegistry] --> MS11[(MS-11)]
    Relay[OutboxRelayService] --> EP[EventPublisherPort]
    EP -.-> REP[ResilientEventPublisher<br/>breaker: n8n-webhook] --> WEP[WebhookEventPublisher] --> N8N[(n8n)]
```

| Breaker | Protects | Counts as failure | Not counted | While open |
| --- | --- | --- | --- | --- |
| `directory-provisioning` | Creation of patient accounts | Directory unreachable or slow | Name in use, weak password | `503`; removing an account to undo a registration is never blocked |
| `patient-registry` | Creation of profiles in MS-11 | MS-11 unreachable, slow or `5xx`, after 3 tries 200 ms apart | Identity card taken (`409`), any other `4xx` (never retried) | `503` and the directory user is deleted; removing a profile to undo a registration is never blocked |
| `n8n-webhook` | Delivery of outbox events | No answer or an answer other than 2xx | | The events wait in the outbox without spending attempts; it goes to `HALF_OPEN` by itself |

The account creation is never retried, because it is not idempotent. The profile in MS-11 is
retried, because the same `PUT` twice leaves one profile.

The values are shared by the breakers and can be changed without rebuilding:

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
  "directory-provisioning": {"state": "OPEN", "failureRate": 60.0, "bufferedCalls": 10, "failedCalls": 6},
  "n8n-webhook": {"state": "CLOSED", "failureRate": -1.0, "bufferedCalls": 0, "failedCalls": 0}}}}}
```

A breaker that is not closed is reported as `UNKNOWN`, never `DOWN`: `/actuator/health`, which the
load balancer and the Docker health check read, stays `UP`, so a directory that is down does not take
the whole service out of rotation.

- Local: `curl http://localhost:8081/actuator/health/resilience`
- QA: nginx blocks `/actuator/` from the internet, so it is read from the host (AWS Systems Manager
  session): `sudo docker exec $(sudo docker ps -qf name=ms01) wget -qO- http://127.0.0.1:8081/actuator/health/resilience`

## Package layout

Base package: `ec.edu.uce.meditrack.identity`.

| Package | Responsibility |
| --- | --- |
| `domain` | Business model and rules, plain Java |
| `application` | Use cases |
| `ports.in` | Operations offered by the service |
| `ports.out` | Needs from external systems |
| `adapters.web` | REST endpoints and HTTP security |
| `adapters.ldap` | Active Directory over LDAPS |
| `adapters.persistence` | PostgreSQL storage |
| `adapters.messaging` | Outbox relay and delivery to n8n |
| `adapters.registry` | MS-11 Patient Registry over HTTP, with its breaker and retry |
| `adapters.scheduling` | Scheduled cleanup of the expired registrations |
| `resilience` | Shared circuit breaker values, registry and health report; used by the adapters only |

Dependencies point inwards. `HexagonalArchitectureTest` fails the build when the core depends on an adapter, on a framework or on Resilience4j.

## Security

Only the health endpoints, the registration, its verification link and the API description are
public. Every other path returns `401` until it is opened explicitly. CORS lets only the MediTrack
clients call the registration from a browser, with no cookie or credential.
