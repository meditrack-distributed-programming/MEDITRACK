# MS-05 Tracking and Deadlines

Spring Boot service (Java 21, hexagonal and event-driven) that follows every referral of MediTrack
through the events of MS-03 and keeps, for each one, its **current stage and since when it waits
there**. It owns a PostgreSQL database and has no public API: it only listens to Kafka.

This first part builds the view. The deadline check that reads it and publishes `DeadlineExceeded`
once per referral, version and stage comes with MED-386 (default 72 hours per stage, from the
IESS manual GCA-P03), and then MS-03 stops its own overdue detector.

## What is kept, and what is not

One row per referral in `referral_tracking`, the read model of MS-05 (CQRS: MS-03 owns the
referral, this table is only built from its events and can be rebuilt by reading the topic again).

| Column | Comes from |
| --- | --- |
| `referral_id`, `version`, `stage` | `referral_id`, `version` and `status` of the payload |
| `waiting_since` | `timestamp_utc` of the envelope: when the referral entered the stage |
| `origin_facility_id`, `destination_facility_id` | The payload; the destination gets the alert later |
| `last_event_id`, `correlation_id` | The envelope, to follow the referral in the logs of MS-03 |

**No clinical data**: the summary, the reason and the patient id of the payload are never read
(LOPDP).

## How it works

- **Only a newer state changes the row.** Inside one version a referral only moves forward
  (submitted, received, accepted or returned, closed); a resubmission starts the next version at
  `SUBMITTED`. An event is applied only if it has a higher version, or the same version and a later
  stage. So the same event read twice, or an old one read again after a restart, changes nothing:
  the consumer is idempotent. The rule lives in the domain (`TrackedReferral.isNewerThan`).
- **Its own consumer group** (`meditrack-ms05-tracking`), independent of the projector of MS-03
  and of MS-09. The position is committed only after the batch is in the database. If the database
  fails, the consumer starts again from the last committed position after 5 seconds, so no event is
  lost.
- **Skipped messages.** A message that cannot be read is logged as `tracking_message_skipped` with
  its partition and offset, never its content, and skipped. The overdue alert of MS-03 changes no
  stage and is ignored.
- **First start.** A new consumer group starts at the beginning of the topic, so it follows every
  referral the topic still keeps (seven days).
- **Two replicas.** Kafka sends the events of one referral to one partition, in order, and one
  partition is read by one replica at a time, so two replicas never write the same referral at once.

Hexagonal packages, as in MS-03, protected by `HexagonalArchitectureTest`:

| Package | Holds |
| --- | --- |
| `domain` | `Stage`, `TrackedReferral` and the rule of which state is newer. No framework |
| `ports.in` / `ports.out` | `TrackReferral` (the use case) and `ReferralTrackingStore` (where the view is kept) |
| `application` | `TrackReferralService`, the use case, only with the domain and the ports |
| `adapters.messaging` | The Kafka consumer and the parser of the contract of MS-03 |
| `adapters.persistence` | The PostgreSQL store |

## Run

The service needs its PostgreSQL database and Kafka. The simplest way is the local compose, from
the repository root in Git Bash (see [`deploy/compose/README.md`](../../deploy/compose/README.md)):

```bash
export MS05_DB_PASSWORD='<choose one>'
./gradlew :services:ms05-tracking:bootJar
docker compose -f deploy/compose/compose.yml up -d --build --wait postgres-ms05 kafka kafka-init ms05
curl http://localhost:8085/actuator/health
```

Expected response: `"status":"UP"`. Then each action on a referral in MS-03 updates its row:

```bash
docker compose -f deploy/compose/compose.yml exec postgres-ms05 \
    psql -U ms05 -d ms05 -c "SELECT referral_id, version, stage, waiting_since FROM referral_tracking ORDER BY updated_at"
```

## Build and test

```bash
./gradlew :services:ms05-tracking:build
```

The functional test uses a temporary PostgreSQL and a temporary Kafka (Testcontainers), so Docker
must be running.

| Test | Checks |
| --- | --- |
| `HexagonalArchitectureTest` | The core (domain, ports, application) knows no adapter, no Spring, no Kafka and no SQL |
| `TrackReferralServiceTest` | The same event twice changes nothing; an older event does not overwrite a newer stage, and a resubmission (version 2) does |
| `ReferralEventConsumerTest` | Against Kafka and PostgreSQL: a submitted then received referral is kept as `RECEIVED` since the receipt; a broken message and the overdue alert do not hold back the next events |

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8085` | HTTP port of the service (only `/actuator/health`) |
| `DB_URL` | `jdbc:postgresql://localhost:5438/ms05` | Own PostgreSQL database |
| `DB_USERNAME` | `ms05` | Own database user |
| `DB_PASSWORD` | empty | Password of that user; never commit it |
| `KAFKA_BOOTSTRAP_SERVERS` | empty | Kafka; empty = the service starts but follows nothing |
| `TRACKING_GROUP_ID` | `meditrack-ms05-tracking` | Consumer group of the service |
| `REFERRALS_TOPIC` | `meditrack.referrals.v1` | Topic of the referral events of MS-03 |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

The database has a time budget: 3 seconds to connect and 5 seconds per statement.
