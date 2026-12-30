# MS-11 Patient Registry

Spring Boot service (Java 21, layered architecture) with the administrative profile of each patient:
the data of section I of the MSP referral form 053 that MediTrack needs (identity card, names,
birth date, sex, contact data, home facility and status). It keeps **no clinical data**. MS-03
asks it whether a patient may be referred, and the web client shows a patient their own profile.
It owns a PostgreSQL database and identifies callers with the tokens of the realm `meditrack` of
Keycloak.

MS-01 and MS-11 are different: MS-01 creates the account of a patient who registers (in the
directory) and the login is done by Keycloak; MS-11 keeps the administrative profile. They share
only the `patient_id`, the `employeeNumber` of the directory that Keycloak writes in the token.

The API is described in [`openapi.yaml`](openapi.yaml).

## API

| Operation | Who may call it |
| --- | --- |
| `GET /api/v1/patients/{patientId}` | The patient themselves, staff of the home facility of the patient, ADMIN |
| `PATCH /api/v1/patients/{patientId}` | Coordinators of the home facility of the patient, ADMIN |
| `GET /api/v1/patients/{patientId}/eligibility` | The patient themselves, any member of staff, ADMIN |

`eligible` is `true` only while the profile is `ACTIVE`. The PATCH changes the phone, the e-mail,
the address or the status; the identity data never changes through the API.

## Run

The service needs its PostgreSQL database. The simplest way is the local compose, from the
repository root in Git Bash (see [`deploy/compose/README.md`](../../deploy/compose/README.md)):

```bash
export MS11_DB_PASSWORD='<choose one>'
./gradlew :services:ms11-patients:bootJar
docker compose -f deploy/compose/compose.yml up -d --build --wait postgres-ms11 ms11
curl http://localhost:8091/actuator/health
```

Expected response: `"status":"UP"`. The compose loads the four synthetic patients of the
directory (`PAT-SYN-0001` to `PAT-SYN-0004`; the last one is `INACTIVE`).

To call the API you need an access token issued by Keycloak, so Keycloak must be running as well
(see [`deploy/keycloak/README.md`](../../deploy/keycloak/README.md)).

## Build and test

```bash
./gradlew :services:ms11-patients:build
```

The tests that start the application use a temporary PostgreSQL (Testcontainers), so Docker must be
running. They cover:

| Test | Checks |
| --- | --- |
| `LayeredArchitectureTest` | Controller, service and repository only depend downwards |
| `PatientsSchemaTest` | The migration, the seed and the constraints of the table |
| `PatientApiTest` | Eligibility, who may see a profile, and a coordinator deactivating a patient |
| `TokenValidationTest` | Token checks and the public health endpoint |

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8091` | HTTP port of the service |
| `DB_URL` | `jdbc:postgresql://localhost:5436/ms11` | Own PostgreSQL database |
| `DB_USERNAME` | `ms11` | Own database user |
| `DB_PASSWORD` | empty | Password of that user; never commit it |
| `FLYWAY_LOCATIONS` | `classpath:db/migration` | Add `classpath:db/seed` to load the synthetic patients |
| `KEYCLOAK_JWKS_URI` | `http://localhost:8180/realms/meditrack/protocol/openid-connect/certs` | Public keys of the realm |
| `KEYCLOAK_ISSUER` | `http://localhost:8180/realms/meditrack` | Expected `iss` claim (the realm as the clients see it) |
| `JWT_AUDIENCE` | `meditrack-api` | Value required in the `aud` claim |
| `MEDITRACK_CORS_ALLOWED_ORIGINS` | the local web and desktop clients | Browser origins allowed to call the API |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

The database has a time budget: 3 seconds to connect and 5 seconds per statement. Past it the API
answers `503` and says nothing about the database. A change of a profile is logged with the
patient id and the subject of the token, never with the new values.
