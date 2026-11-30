# MS-01 Identity and Access

Spring Boot service (Java 21, hexagonal architecture) for login against Active Directory over LDAPS, RS256 tokens, JWKS, roles, facility scopes and service tokens.

> Status: sign-in with Active Directory, RS256 access tokens, the public keys (JWKS) and the service tokens are implemented.

## Run

The service needs its database. From the repository root, in Git Bash:

```bash
export MS01_DB_PASSWORD='choose-a-local-password'
docker compose -f deploy/compose/docker-compose.yml up -d --wait postgres-ms01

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
docker compose -f deploy/compose/docker-compose.yml stop postgres-ms01
docker compose -f deploy/compose/docker-compose.yml rm -sf postgres-ms01
docker volume rm meditrack_postgres-ms01-data

export MS01_DB_PASSWORD='choose-a-new-local-password'
docker compose -f deploy/compose/docker-compose.yml up -d --wait postgres-ms01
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
docker compose -f deploy/compose/docker-compose.yml up -d --wait
MSYS_NO_PATHCONV=1 docker compose -f deploy/compose/docker-compose.yml cp \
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
| `POST /api/v1/auth/token` | Client credentials | Service token for an automation |
| `GET /.well-known/jwks.json` | Public | Public keys that verify the tokens |
| `GET /actuator/health` | Public | State of the service |
| `GET /swagger-ui.html` | Public | Swagger UI |
| `GET /v3/api-docs` | Public | OpenAPI description |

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

Time limits: 2 seconds to connect and 3 seconds to wait for an answer. Passwords are never stored or logged. Retries and the circuit breaker are added by their own tasks.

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

Dependencies point inwards. `HexagonalArchitectureTest` fails the build when the core depends on an adapter or on a framework.

## Security

Only the health endpoints, the login, the service token endpoint, the public keys and the API
description are public. Every other path returns `401` until it is opened explicitly.
