# Docker Compose

Compose files for the local environment.

| Service | Purpose | Address on this computer |
| --- | --- | --- |
| `samba-ad` | Active Directory compatible domain controller | `ldaps://localhost:636` |
| `postgres-ms01` | PostgreSQL database of MS-01 | `localhost:5433` |
| `dynamodb-local` | DynamoDB database of MS-06, in memory | `http://localhost:8000` |
| `postgres-ms02` | PostgreSQL database of MS-02, own user | `localhost:5434` |
| `postgres-ms03` | PostgreSQL database of MS-03, own user | `localhost:5435` |
| `ms02` | MS-02 Healthcare Facilities (catalog of facilities), container | `http://localhost:8082` |
| `ms03` | MS-03 Referral Management, container | `http://localhost:8083` |
| `n8n` | Patient emails, see [automation/n8n](../../automation/n8n/README.md) | `http://localhost:5678` |

MS-01 and MS-06 run on this computer as jars, started by [`run-local.sh`](../../automation/n8n/run-local.sh). MS-02 and MS-03 run here as containers: they are the same images that later run on ECS in AWS. MS-03 asks MS-02 for the facilities at `http://ms02:8082`, and both download the public keys of MS-01 from `host.docker.internal:8081`, so they start even if MS-01 is not running yet (a request with a token then needs MS-01).

## Commands

Run them from the repository root. Each database needs a local password, which you choose and
export before the first start. Ports 5433, 5434 and 5435 avoid a PostgreSQL installed on the
computer.

```bash
export MS01_DB_PASSWORD='choose-a-local-password'
export MS02_DB_PASSWORD='choose-another-local-password'
export MS03_DB_PASSWORD='choose-another-local-password'
# Receives the warnings of n8n; needed whenever the n8n container is created
export MEDITRACK_MAIL_FROM='you@gmail.com'

# The images of MS-02 and MS-03 copy a jar: build it first
./gradlew :services:ms02-facilities:bootJar :services:ms03-referrals:bootJar

# Build and start, and wait until the services are healthy
docker compose -f deploy/compose/compose.yml up -d --build --wait

# State and logs
docker compose -f deploy/compose/compose.yml ps
docker compose -f deploy/compose/compose.yml logs samba-ad

# Stop, keeping the data
docker compose -f deploy/compose/compose.yml down

# Stop and delete the data: the next start creates a new domain and new passwords
docker compose -f deploy/compose/compose.yml down -v
```

No `.env` file is needed. To change a default, copy `.env.example` to `.env`. The password of each database is set when its volume is created; to change it, delete the volume.

## The four services with one command

`bash automation/n8n/run-local.sh` starts the directory, MS-06, MS-01, MS-02 and MS-03 (each database is deleted when the script stops) and waits until all of them are healthy. It needs n8n running, see [automation/n8n](../../automation/n8n/README.md). MS-02 and MS-03 start there as jars on ports 8082 and 8083, like MS-01 and MS-06, with databases on ports 5498 and 5497; do not start the `ms02` and `ms03` containers of this file at the same time.

## Check MS-02 and MS-03

```bash
curl http://localhost:8082/actuator/health
curl http://localhost:8083/actuator/health
# State of the circuit breaker of MS-03 towards MS-02: facility-catalog, CLOSED
curl http://localhost:8083/actuator/health/resilience
```

Every other endpoint answers 401 without the token of MS-01.
