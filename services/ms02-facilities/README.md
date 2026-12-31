# MS-02 Healthcare Facilities

Spring Boot service (Java 21, layered architecture) with the catalog of the healthcare facilities
that take part in a referral: hospitals, clinics and health centers. MS-03 Referral Management reads
it to know where a patient can be sent, and the web client reads it to fill the destination list.
It owns its database, a PostgreSQL database of its own, and identifies callers with the tokens of
the realm `meditrack` of Keycloak.

> Status: the database, the validation of Keycloak tokens, the read endpoints and the administration
> endpoints are ready.

The API is written **contract first** in [`openapi.yaml`](openapi.yaml). A test
(`OpenApiContractTest`) fails the build when the running API and that file say different things.

## Run

The service needs its PostgreSQL database. From the repository root, in Git Bash. Choose your own
password and never commit it:

```bash
export DB_PASSWORD='<choose one>'

docker run -d --name ms02-postgres -p 5434:5432 \
  -e POSTGRES_DB=ms02 -e POSTGRES_USER=ms02 -e POSTGRES_PASSWORD="$DB_PASSWORD" \
  postgres:17-alpine

# FLYWAY_LOCATIONS with db/seed also loads the four synthetic facilities
FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed \
./gradlew :services:ms02-facilities:bootRun
```

In another terminal:

```bash
curl http://localhost:8082/actuator/health
```

Expected response: `"status":"UP"`. It reports `DOWN` when the database cannot be reached. To stop
and remove the database: `docker rm -f ms02-postgres`.

To call the API you need an access token issued by Keycloak, so Keycloak must be running as well
(it publishes the public keys that MS-02 uses to check the token; see `deploy/keycloak/README.md`). Swagger UI is at
`http://localhost:8082/swagger-ui.html`; press **Authorize** and paste a token.

## Build and test

```bash
./gradlew :services:ms02-facilities:build
```

The tests that start the application use a temporary PostgreSQL (Testcontainers), so Docker must be
running. They cover:

| Test | Checks |
| --- | --- |
| `LayeredArchitectureTest` | Controller, service and repository only depend downwards |
| `FacilitiesSchemaTest` | The migration, the seed and the constraints of the table |
| `FacilityReadApiTest`, `FacilityStoreUnavailableTest` | Reading the catalog, filters, 400, 404 and 503 |
| `FacilityAdminApiTest` | Creating, changing and deactivating, and that only ADMIN may |
| `TokenValidationTest`, `CorsTest`, `HealthEndpointTest` | Token checks, allowed origins, health |
| `OpenApiContractTest` | The running API against `openapi.yaml` |

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8082` | HTTP port of the service |
| `DB_URL` | `jdbc:postgresql://localhost:5434/ms02` | Own PostgreSQL database |
| `DB_USERNAME` | `ms02` | Own database user |
| `DB_PASSWORD` | empty | Password of that user; never commit it |
| `FLYWAY_LOCATIONS` | `classpath:db/migration` | Add `classpath:db/seed` to load the synthetic facilities |
| `KEYCLOAK_JWKS_URI` | `http://localhost:8180/realms/meditrack/protocol/openid-connect/certs` | Public keys of the realm |
| `KEYCLOAK_ISSUER` | `http://localhost:8180/realms/meditrack` | Expected `iss` claim (the realm as the clients see it) |
| `JWT_AUDIENCE` | `meditrack-api` | Value required in the `aud` claim |
| `API_DOCS_ENABLED` | `true` | Publishes Swagger UI and the OpenAPI document |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

The database has a time budget: 3 seconds to connect and 5 seconds per statement. Past it the API
answers `503` and says nothing about the database.

## Data model

One table, `facilities`, created by the Flyway migration `V1__create_facilities.sql`:

| Column | Rule |
| --- | --- |
| `id` | Primary key. Lowercase letters, digits and hyphens, 3 to 40 characters, for example `hospital-b`. Equal to the `facility_id` claim that Keycloak writes in the token of a staff member |
| `name` | Required, not blank, at most 120 characters |
| `network_id` | Required, not blank, at most 40. Facilities with the same value belong to the same network, so MS-03 can tell an internal referral from an external one |
| `care_level` | `PRIMARY`, `SECONDARY` or `TERTIARY` |
| `traumatology_enabled` | True when the facility can receive traumatology referrals |
| `active` | True by default. A facility is never deleted: it is deactivated |

The database itself rejects a bad id, a blank name or network, an unknown care level and a duplicate
id, so no code path can store invalid data. The seed `R__seed_synthetic_facilities.sql` loads four
synthetic facilities in two networks and never overwrites what an administrator changed.

## Architecture

MS-02 uses a layered architecture. It is a small service centred on one table, with little business
logic, so layers are enough and easy to follow.

Base package: `ec.edu.uce.meditrack.facilities`.

| Package | Layer | Responsibility |
| --- | --- | --- |
| `controller` | Presentation | REST endpoints, request bodies and problem details |
| `service` | Business | Rules of the catalog |
| `repository` | Data access | PostgreSQL storage |
| `model` | Shared | Data of the catalog and its failures, plain Java |
| `config` | Configuration | HTTP security, token validation, OpenAPI |

The allowed direction is `controller`, then `service`, then `repository`; no layer skips one or
calls upwards, and the model knows no framework. `LayeredArchitectureTest` fails the build when a
rule is broken. MS-02 uses only REST: it has no events because nothing else needs to react to a
change in the catalog.

## API

Reading the catalog is public. Creating or changing a facility needs `Authorization: Bearer <token>`
with a token of Keycloak. Errors are problem details (RFC 9457).

| Method and path | Who | Description |
| --- | --- | --- |
| `GET /api/v1/facilities` | Anyone, no token needed | Facilities ordered by name. Filters: `active` (default `true`), `traumatologyEnabled`, `networkId` |
| `GET /api/v1/facilities/{id}` | The same | One facility, active or not, so an old referral keeps showing its name |
| `POST /api/v1/facilities` | ADMIN | Adds a facility, created active. Answers `201` with `Location` |
| `PATCH /api/v1/facilities/{id}` | ADMIN | Changes only the fields that were sent; `active=false` deactivates. The id never changes |

There is no delete operation.

```json
{
  "items": [
    {"id": "hospital-b", "name": "Hospital B", "networkId": "network-north",
     "careLevel": "SECONDARY", "traumatologyEnabled": true, "active": true}
  ]
}
```

| Status | Meaning |
| --- | --- |
| `400` | A field is missing, wrong or not allowed, a filter is wrong, or a PATCH has nothing to change |
| `401` | Missing token on a change, or an invalid token on any request |
| `403` | Valid token without the required role or scope |
| `404` | There is no facility with that id |
| `409` | A facility with that id already exists |
| `503` | The database cannot answer; nothing was changed |

## Security

`/actuator/health` and its probes, Swagger UI, the OpenAPI document and the reading of the catalog
are public. Changing the catalog needs a token issued by Keycloak with the role `ADMIN`. Every other
path is denied. A request that sends an invalid token is refused with `401`, even when it only reads.

Why reading is public (US-63): a person who registers is not signed in yet and must choose the
facility where they are treated. The list of public facilities is public information in real life
too (the GeoSalud map of the Ministry of Public Health), and the catalog holds no patient data.

MS-02 checks each token itself, with no call to Keycloak per request: signature (RS256, keys published
by the realm), `iss` (`KEYCLOAK_ISSUER`), `aud` (`meditrack-api`) and expiry. The keys are downloaded
from `KEYCLOAK_JWKS_URI` with 2 s to connect and 3 s to read and kept in memory. Keycloak is the only
issuer since US-57: the old tokens of MS-01 are refused. The `roles` claim becomes the
Spring roles, the `scope` claim becomes authorities, and the `sub` claim identifies who made a change:
every change writes a log line with the facility id and that subject, not the content.

Only the clients of MediTrack may call the API from a browser (`MEDITRACK_CORS_ALLOWED_ORIGINS`).

## Postman

[`postman/ms02-facilities.postman_collection.json`](postman/ms02-facilities.postman_collection.json)
has 18 requests with checks, in the order to run them: reading and filtering, the refused cases, and
the whole life of a facility (add, rename, deactivate, still readable, no delete). Import it in
Postman, set the variables `admin_token` and `patient_token` with tokens issued by Keycloak, and run the
collection. Each run creates a new facility with a new code, because a facility can never be deleted.
