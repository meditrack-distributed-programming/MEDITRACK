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
| `postgres-ms05` | PostgreSQL database of MS-05, own user | `localhost:5438` |
| `ms05` | MS-05 Tracking and Deadlines (stage of each referral, from the events of MS-03, the list of the receiving coordinators and their live alerts), container | `http://localhost:8085` |
| `postgres-ms09` | PostgreSQL database of MS-09, own user | `localhost:5437` |
| `ms09` | MS-09 Audit (trail of the events of MS-03), container | `http://localhost:8089` |
| `postgres-ms11` | PostgreSQL database of MS-11, own user | `localhost:5436` |
| `ms11` | MS-11 Patient Registry (administrative profile of the patients), container | `http://localhost:8091` |
| `kafka` | Kafka 3.9 in KRaft mode, one node. Events of MS-03 | `localhost:9092` |
| `kafka-init` | One-shot job: creates the topic `meditrack.referrals.v1` (3 partitions) and exits | none |
| `rabbitmq` | RabbitMQ 4 with the management, MQTT, Web MQTT and HTTP authorization plugins, vhost `meditrack`. MQTT settings in [`rabbitmq-mqtt.conf`](rabbitmq-mqtt.conf) | AMQP `localhost:5672`, console `http://localhost:15672`, MQTT `localhost:1883`, Web MQTT `ws://localhost:15675/ws` |
| `rabbitmq-init` | One-shot job: imports the queues of [`rabbitmq-definitions.json`](rabbitmq-definitions.json) and the user `ms05-mqtt` of [`rabbitmq-mqtt-user.json`](rabbitmq-mqtt-user.json), and exits | none |
| `opensearch` | OpenSearch 2.17, one node, security plugin off (local only): read model of the referrals | `http://localhost:9200` |
| `n8n` | Patient emails, see [automation/n8n](../../automation/n8n/README.md) | `http://localhost:5678` |
| `keycloak` | Keycloak 26.8.4, realm `meditrack` federated with `samba-ad`. Profile `keycloak`, see [deploy/keycloak](../keycloak/README.md) | `http://localhost:8180` |
| `postgres-keycloak` | PostgreSQL database of Keycloak, in memory. Profile `keycloak` | none |

MS-01 and MS-06 run on this computer as jars, started by [`run-local.sh`](../../automation/n8n/run-local.sh). MS-02, MS-03, MS-05, MS-09 and MS-11 run here as containers: they are the same images that later run on ECS in AWS. MS-03 asks MS-02 for the facilities at `http://ms02:8082`. MS-02, MS-03, MS-05, MS-09 and MS-11 check the tokens with the public keys of Keycloak (`http://keycloak:8080`), so they start even if Keycloak is not running yet (a request with a token then needs the profile `keycloak`). When a patient registers, MS-01 creates the profile in MS-11 through its internal route (US-63); both get the same `MS11_INTERNAL_TOKEN`. MS-05 and MS-09 read the topic of MS-03, each with its own consumer group: MS-05 keeps the stage of every referral and MS-09 the audit trail, each in its own database. MS-05 also publishes the live deadline alerts on the MQTT plugin of RabbitMQ, and RabbitMQ asks MS-05 (`http://ms05:8085/internal/v1/mqtt/*`) whether a receiving coordinator may read them; without `ms05` running, RabbitMQ refuses those connections and everything else keeps working.

## Commands

Run them from the repository root. Each database needs a local password, which you choose and
export before the first start. Ports 5433 to 5438 avoid a PostgreSQL installed on the computer.

```bash
export MS01_DB_PASSWORD='choose-a-local-password'
export MS02_DB_PASSWORD='choose-another-local-password'
export MS03_DB_PASSWORD='choose-another-local-password'
export MS05_DB_PASSWORD='choose-another-local-password'
export MS09_DB_PASSWORD='choose-another-local-password'
export MS11_DB_PASSWORD='choose-another-local-password'
# Shared by MS-01 and MS-11 for the registration of patients; run-local.sh gives it to MS-01
export MS11_INTERNAL_TOKEN="$(openssl rand -hex 32)"
# Password of the RabbitMQ user `meditrack`; required, there is no default
export RABBITMQ_PASSWORD='choose-another-local-password'
# Password of `ms05-mqtt`, the RabbitMQ user that publishes the live alerts of MS-05 (letters and
# digits only); empty = no live alerts
export MS05_MQTT_PASSWORD="$(openssl rand -hex 16)"
# Receives the warnings of n8n; needed whenever the n8n container is created
export MEDITRACK_MAIL_FROM='you@gmail.com'

# The images of MS-02, MS-03, MS-05, MS-09 and MS-11 copy a jar: build it first
./gradlew :services:ms02-facilities:bootJar :services:ms03-referrals:bootJar \
    :services:ms05-tracking:bootJar :services:ms09-audit:bootJar :services:ms11-patients:bootJar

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

## Keycloak

Keycloak and its database belong to the profile `keycloak`, so the command above does not start them. Start them with `bash deploy/keycloak/start-local.sh`, which passes them the certificate of the directory and the password of `svc-keycloak`, and check them with `bash deploy/keycloak/verify-realm.sh`. See [deploy/keycloak](../keycloak/README.md).

MS-02 and MS-03 accept the tokens of Keycloak next to those of MS-01 (US-58): they download its keys from `http://keycloak:8080` and expect the issuer `http://localhost:8180/realms/meditrack` (`KEYCLOAK_URL` changes it). Without Keycloak running they keep accepting the tokens of MS-01.

## Message brokers and OpenSearch

Kafka carries the events of MS-03 (outbox relay, topic `meditrack.referrals.v1`, key = referral id). RabbitMQ is the work queue between the two n8n workflows: the queue `meditrack.referrals.delivery.work`, retry queues of 10, 30 and 90 seconds that send the job back to the work queue when their time ends, and a dead-letter queue `.dlq`. The alert of an overdue referral is one more event on the same Kafka topic. OpenSearch holds the read model of the referrals.

The topic and the queues are created by the one-shot jobs `kafka-init` and `rabbitmq-init`, which `ms03` and `n8n` wait for. Both jobs are safe to run again.

Memory: Kafka uses about 300 MB, OpenSearch about 850 MB, RabbitMQ about 90 MB and Keycloak about 750 MB. With MS-02, MS-03, n8n and the databases, Docker needs about 5 GB. On Docker Desktop with WSL 2 the limit is set in `%UserProfile%\.wslconfig` (`[wsl2]`, `memory=5GB`).

To start only the brokers:

```bash
docker compose -f deploy/compose/compose.yml up -d --wait kafka rabbitmq opensearch
```

Check that they work (publishes and reads back an event, a job through the retry and dead-letter queues, and the cluster health of OpenSearch):

```bash
RABBITMQ_PASSWORD="$RABBITMQ_PASSWORD" bash deploy/compose/check-brokers.sh
```

Set `COMPOSE_PROJECT=<name>` if the project has another name than `meditrack`. The script prints one `OK` line per check and ends with `All the checks passed`.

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
