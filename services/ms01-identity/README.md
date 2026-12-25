# MS-01 Identity and Access

Spring Boot service (Java 21, hexagonal architecture) for login against Active Directory over LDAPS, RS256 tokens, JWKS, roles, facility scopes and service tokens.

> Status: sign-in with Active Directory, RS256 access tokens, the public keys (JWKS) and the service tokens are implemented.

## Run

The service needs its database. From the repository root, in Git Bash:

```bash
export MS01_DB_PASSWORD='choose-a-local-password'
docker compose -f deploy/compose/compose.yml up -d --wait postgres-ms01

DB_PASSWORD="$MS01_DB_PASSWORD" \
FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed \
JWT_EPHEMERAL_KEY=true \
./gradlew :services:ms01-identity:bootRun
```

The service does not start without a signing key. `JWT_EPHEMERAL_KEY=true` generates a temporary one,
only for local development.

In another terminal:

```bash
curl http://localhost:8081/actuator/health
```

Expected response: `"status":"UP"`, which includes the state of the database. The directory is contacted only when somebody signs in, so the service also starts without it.

## Forgotten passwords

**Database password (`MS01_DB_PASSWORD`).** PostgreSQL stores this password inside its volume the
first time the database starts, so changing the variable alone does not work. To choose a new one,
recreate the volume. The database is rebuilt from the migrations and the synthetic seed, so no
application data is lost. In Git Bash, from the repository root:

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


## Sign in with the local directory

Start the database and the Samba controller, export the certificate of its authority and run the
service. In Git Bash, from the repository root:

```bash
export MS01_DB_PASSWORD='choose-a-local-password'
docker compose -f deploy/compose/compose.yml up -d --wait
MSYS_NO_PATHCONV=1 docker compose -f deploy/compose/compose.yml cp \
  samba-ad:/var/lib/samba/private/tls/ca.crt ./meditrack-local-ca.crt

DB_PASSWORD="$MS01_DB_PASSWORD" \
FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed \
JWT_EPHEMERAL_KEY=true \
LDAP_CA_CERTIFICATE="$(pwd -W)/meditrack-local-ca.crt" \
./gradlew :services:ms01-identity:bootRun
```

The passwords of the synthetic users are generated inside the container; see
`deploy/samba-ad/README.md`. In another terminal, read one without showing it and sign in:

```bash
read -rsp 'Password of physician01: ' PASSWORD; echo
curl -i http://localhost:8081/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"physician01\",\"password\":\"$PASSWORD\"}"
```

A token is a credential: do not publish it in screenshots, issues or logs.

MediTrack links each account with the identifier of its directory account at the first sign-in. If
the directory is created again, the identifiers change: delete the database volume too.

## API

| Method and path | Access | Description |
| --- | --- | --- |
| `POST /api/v1/auth/login` | Public | Body `{"username","password"}` |
| `POST /api/v1/auth/refresh` | Session cookie or body | New access token and new session token |
| `POST /api/v1/auth/logout` | Session cookie or body | Closes the session and deletes the cookie |
| `POST /api/v1/auth/token` | Client credentials | Service token for an automation |
| `GET /.well-known/jwks.json` | Public | Public keys that verify the tokens |
| `GET /actuator/health` | Public | State of the service |
| `GET /swagger-ui.html` | Public | Swagger UI |
| `GET /v3/api-docs` | Public | OpenAPI description |

A login also sets the `meditrack_session` cookie (HttpOnly, Secure, SameSite=Strict, path
`/api/v1/auth`). The web client exchanges it on `/refresh` after a page reload and before the
access token expires. Each cookie works once; a reused cookie closes the whole session. A session
ends after 30 minutes without use (`MEDITRACK_SESSION_IDLE_TIMEOUT`) or 8 hours after the sign-in
(`MEDITRACK_SESSION_MAX_LIFETIME`), following NIST SP 800-63B AAL2. Only the SHA-256 hash of the
cookie is stored, in the `refresh_tokens` table.

Desktop and mobile clients cannot use the cookie. They send the header `X-MediTrack-Client: native`:
`/login` and `/refresh` then return the session token in the `refresh_token` field of the body
instead of the cookie, and `/refresh` and `/logout` read it from the body
`{"refresh_token": "..."}`. The client keeps it in the secure storage of the device (Electron
`safeStorage`, Android Keystore). In this mode the cookie is ignored, and without the header the
body is ignored, so a web page never receives its own session token.

A successful login answers `200`:

```json
{"access_token": "<signed token>", "token_type": "Bearer", "expires_in": 900}
```

| Status | Meaning |
| --- | --- |
| `400` | The body is not valid JSON |
| `401` | Wrong credentials, disabled account or account without MediTrack roles; always the same answer |
| `503` | The directory or the database cannot answer |

The token is signed with RS256, lasts 15 minutes and carries `iss`, `aud`, `sub` (identifier of the
MediTrack account), `roles`, `facility_id` (accounts with a facility), `patient_id` (patients only),
`iat`, `exp` and `jti`.

Each response has an `X-Correlation-Id` header. The same value appears in the log lines of the
request, and a value sent by the caller is reused. Logs are one JSON object per line; every login
attempt records the user name and the result, never the password or the token.

## Service tokens

Automations such as n8n call MediTrack without a person. They ask for a token with the OAuth 2.0
client credentials grant, as a form (`application/x-www-form-urlencoded`), authenticating with HTTP
Basic or with the fields `client_id` and `client_secret`:

```bash
curl -s http://localhost:8081/api/v1/auth/token \
  -u "n8n:$N8N_CLIENT_SECRET" -d grant_type=client_credentials
```

```json
{"access_token": "<signed token>", "token_type": "Bearer", "expires_in": 300,
 "scope": "notifications:create"}
```

The token lasts 5 minutes and carries `sub` = `service:n8n` and `scope`. It has no `roles`, so the
endpoints for people refuse it.

| Status and `error` | Meaning |
| --- | --- |
| `400 invalid_request` | Missing `grant_type`, a repeated field or two ways of authentication |
| `400 unsupported_grant_type` | The grant is not `client_credentials` |
| `400 invalid_scope` | A permission that the client does not have |
| `401 invalid_client` | Unknown or disabled client, or wrong secret; always the same answer |
| `503` | The database cannot answer |

The client `n8n` is registered when MS-01 starts, if `N8N_CLIENT_SECRET` is set. Generate it with
`openssl rand -hex 32`, keep it only in the secret store and in the credentials of n8n, and never in
Git, workflow exports or screenshots. MS-01 stores a BCrypt hash. Changing the variable and
restarting replaces the secret. To disable a client, set its `status` to `DISABLED` in
`service_clients`.

## Patient registration

A patient creates an account with a user name, a password and an email address. Only the `PATIENT`
role can be obtained this way: staff accounts are created by an administrator in Active Directory.

```text
POST /api/v1/auth/register  {"username", "password", "email"}
  1. MS-01 creates the user in OU=Patients over LDAPS, signed in as svc-register:
     disabled, with its email, its patient_id (employeeNumber) and membership of
     the PATIENT group; a refused password or a failed step leaves nothing
  2. One PostgreSQL transaction: PENDING account + PATIENT role + patient_id
     + SHA-256 of the verification token + outbox event PatientRegistered
     (if it fails, the directory user is deleted again)
  3. The outbox relay sends PatientRegistered to the n8n webhook, which emails the link
GET /api/v1/auth/verify?token=...
  4. The directory user is enabled, then the account becomes ACTIVE and the event
     PatientActivated is stored in the outbox (if the directory fails, the link
     stays valid and can be opened again)
  5. n8n sends the welcome email and creates the welcome notice in MS-06
POST /api/v1/auth/login  works from now on; before step 4 it answers 401
```

```bash
curl -s http://localhost:8081/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"patient.demo1","password":"<a password>","email":"you+demo1@example.com"}'
```

```json
{"username": "patient.demo1", "status": "PENDING_VERIFICATION",
 "message": "Check your email to activate the account"}
```

| Status | Meaning |
| --- | --- |
| `201` | Registered; the verification email is on its way |
| `400` | Invalid field, or a password refused by the password policy of Active Directory |
| `409` | Username not available (MediTrack or directory account); nothing about it is reported |
| `503` | The directory or the database cannot answer, or `LDAP_REGISTRAR_PASSWORD` is not set |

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

`PatientActivated` carries `account_id` (the `sub` of the patient's tokens, used as `recipient_id` in
MS-06), `username` and `email`.

## Public keys and key rotation

`GET /.well-known/jwks.json` publishes the public keys in JWK Set format (RFC 7517), each with its
`kid`. The header of every token names the `kid` of the key that signed it. Other services download
the keys once, keep them for up to 5 minutes (`Cache-Control: max-age=300`) and verify each token
locally. Private parameters are never published.

To rotate the signing key without rejecting valid tokens:

1. Generate a new RSA key of at least 2048 bits and store it in the secret of `JWT_PRIVATE_KEY`.
2. Put the public key of the old one in `JWT_PREVIOUS_PUBLIC_KEY` and restart MS-01. Both keys are
   published; new tokens use the new key.
3. After 20 minutes (15 of token lifetime plus 5 of cache) remove `JWT_PREVIOUS_PUBLIC_KEY` and
   restart again.

To obtain the public key of a PEM private key: `openssl pkey -in old.pem -pubout`. Keys stay out of
Git; when the value is kept in one line, `\n` is accepted in place of the line breaks.

## Build and test

```bash
./gradlew :services:ms01-identity:build
```

The tests that start the application use a temporary PostgreSQL, so Docker must be running. `SambaDirectoryIntegrationTest` and `LoginFlowIntegrationTest` also build a temporary domain controller from `deploy/samba-ad`, which takes a few minutes; they are skipped when Docker is not running.

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8081` | HTTP port of the service |
| `DB_URL` | `jdbc:postgresql://localhost:5433/ms01` | PostgreSQL database |
| `DB_USERNAME` | `ms01` | User of the database |
| `DB_PASSWORD` | empty | Password of the database |
| `FLYWAY_LOCATIONS` | `classpath:db/migration` | Add `classpath:db/seed` to load the synthetic accounts |
| `LDAP_URL` | `ldaps://localhost:636` | Domain controller; only `ldaps` is accepted |
| `LDAP_DOMAIN` | `meditrack.local` | Domain appended to the user name |
| `LDAP_BASE_DN` | `OU=MediTrack,DC=meditrack,DC=local` | Branch that holds the MediTrack accounts |
| `LDAP_CA_CERTIFICATE` | empty | PEM file of the directory certificate authority; when empty only public authorities are trusted |
| `JWT_PRIVATE_KEY` | empty | RSA private key (PKCS#8 PEM, 2048 bits or more) that signs the tokens, taken from a secret |
| `JWT_PREVIOUS_PUBLIC_KEY` | empty | Public key (PEM) of the previous signing key, published during a rotation |
| `JWT_EPHEMERAL_KEY` | `false` | Generates a temporary key when there is none; only for local development |
| `JWT_ISSUER` | `meditrack-ms01` | `iss` claim |
| `JWT_AUDIENCE` | `meditrack-api` | `aud` claim |
| `N8N_CLIENT_SECRET` | empty | Secret of the n8n client, 32 to 72 characters; empty to skip its registration |
| `LDAP_REGISTRAR_USERNAME` | `svc-register` | Service account that registers patients |
| `LDAP_REGISTRAR_PASSWORD` | empty | Its password, from a secret; empty answers `503` to registrations |
| `LDAP_PATIENTS_OU` | `OU=Patients,OU=MediTrack,DC=meditrack,DC=local` | Unit where patient accounts are created |
| `REGISTRATION_VERIFICATION_URL` | `http://localhost:8081/api/v1/auth/verify` | Address of the link sent by email |
| `N8N_WEBHOOK_URL` | empty | n8n webhook of the outbox events; empty keeps them waiting |
| `N8N_WEBHOOK_TOKEN` | empty | Shared secret sent to the webhook, from a secret |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |
| `API_DOCS_ENABLED` | `true` | Publishes Swagger UI and the OpenAPI description |

Spring Boot does not read `.env` files by itself: export the variables in the shell or pass them through Docker Compose.

## Data model

Flyway creates the schema when the service starts (`db/migration`). No credential of a person is stored.

| Table | Content |
| --- | --- |
| `app_accounts` | MediTrack accounts: user name, directory identifier and status |
| `role_assignments` | Roles of each account: `ORIGINATING_PHYSICIAN`, `ORIGINATING_COORDINATOR`, `RECEIVING_COORDINATOR`, `PATIENT`, `SUPERVISOR`, `ADMIN` |
| `facility_scopes` | Facility of each account; the facility catalog belongs to MS-02 |
| `patient_links` | Synthetic patient of each patient account |
| `service_clients` | Machine clients: identifier, BCrypt hash of the secret, permissions and status |
| `email_verifications` | Email of each registered patient, SHA-256 of its link token, expiry and use |
| `outbox_events` | Transactional outbox: events for n8n, their status, attempts and next attempt |

`app_accounts.status` is `PENDING` for a registered patient until the link is opened, then
`ACTIVE`.

The synthetic data (`db/seed`) assigns 23 of the 24 directory users to the six roles and to the
facilities `center-a`, `hospital-b` and `hospital-c`. `mtadmin04` has no assignment on purpose. It
only adds missing accounts, so running it again never undoes a change.

`ad_object_guid` is empty until the first sign-in: each directory generates its own identifiers, so
the synthetic data can only name the users.

## Directory authentication

`DirectoryPort` is implemented by `adapters.ldap`:

1. The user name and password are checked first. An empty password never reaches the directory.
2. The adapter signs in over LDAPS as `user@domain`, trusting the configured certificate authority and verifying the host name.
3. With the same connection it reads `sAMAccountName`, `objectGUID` and `userAccountControl` of that account.

| Situation | Result |
| --- | --- |
| Valid and enabled account inside the base branch | The account and its stable identifier |
| Wrong password, unknown user, disabled or locked account, account outside the base branch | `InvalidCredentialsException`, the same for all of them |
| Directory unreachable, too slow or not trusted | `DirectoryUnavailableException` |

Time limits: 2 seconds to connect and 3 seconds to wait for an answer. Passwords are never stored or logged. The calls go through a circuit breaker (next section).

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
    SignIn[SignInService] --> DP[DirectoryPort]
    DP -.-> RDP[ResilientDirectoryPort<br/>breaker: directory] --> LDA[LdapDirectoryAdapter] --> AD[(Active Directory)]
    Register[RegisterPatientService] --> PP[DirectoryProvisioningPort]
    PP -.-> RPP[ResilientProvisioningPort<br/>breaker: directory-provisioning] --> LPA[LdapProvisioningAdapter] --> AD
    Relay[OutboxRelayService] --> EP[EventPublisherPort]
    EP -.-> REP[ResilientEventPublisher<br/>breaker: n8n-webhook] --> WEP[WebhookEventPublisher] --> N8N[(n8n)]
```

| Breaker | Protects | Counts as failure | Not counted | While open |
| --- | --- | --- | --- | --- |
| `directory` | Sign-in | Directory unreachable or slow | Wrong password, unknown, disabled or locked account | `503`, the directory is not called |
| `directory-provisioning` | Creation of patient accounts | Directory unreachable or slow | Name in use, weak password | `503`; removing an account to undo a registration is never blocked |
| `n8n-webhook` | Delivery of outbox events | No answer or an answer other than 2xx | | The events wait in the outbox without spending attempts; it goes to `HALF_OPEN` by itself |

The account creation is never retried, because it is not idempotent.

The values are shared by the three breakers and can be changed without rebuilding:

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
  "directory": {"state": "OPEN", "failureRate": 60.0, "bufferedCalls": 10, "failedCalls": 6},
  "directory-provisioning": {"state": "CLOSED", "failureRate": -1.0, "bufferedCalls": 0, "failedCalls": 0},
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
| `adapters.jwt` | RS256 tokens and public keys |
| `adapters.persistence` | PostgreSQL storage |
| `adapters.messaging` | Outbox relay and delivery to n8n |
| `resilience` | Shared circuit breaker values, registry and health report; used by the adapters only |

Dependencies point inwards. `HexagonalArchitectureTest` fails the build when the core depends on an adapter, on a framework or on Resilience4j.

## Security

Only the health endpoints, the login, the service token endpoint, the public keys and the API
description are public. Every other path returns `401` until it is opened explicitly.
