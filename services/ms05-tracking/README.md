# MS-05 Tracking and Deadlines

Spring Boot service (Java 21, hexagonal and event-driven) that follows every referral of MediTrack
through the events of MS-03, keeps for each one its **current stage and since when it waits
there**, and publishes **`DeadlineExceeded` once per referral, version and stage** when it waits
too long. It owns a PostgreSQL database. Its only public operation is the list of the receiving
coordinators, `GET /api/v1/tracking/pending` (SRS FR-028).

## Deadlines

| Stage | Waits for | Default | QA and tests |
| --- | --- | --- | --- |
| `SUBMITTED` | the destination to confirm the receipt | 72 h | a few minutes |
| `RECEIVED` | the destination to accept or return it | 72 h | a few minutes |

The 72 hours come from the IESS manual GCA-P03 (an answer within 72 working hours, otherwise it
counts as negative). Calendar hours are used, not working hours, to keep the rule simple: on a
weekend the alert comes earlier, which is safer for the patient. The norm of the MSP (2013) has
no rule in hours; its 7-day counter-referral and the 15-day derivation of the IESS are not
checked yet (they would be one more row of this table). The rule lives in the domain
(`DeadlinePolicy`).

The SRS gives this job to MS-03 only "until MS-05 exists". Wherever MS-05 runs, the old detector
of MS-03 is off (`RECEIPT_OVERDUE_ENABLED=false`), so a warning never comes twice.

**Who is warned.** n8n turns each `DeadlineExceeded` into one notice in the inbox of the physician
who sent the referral (`RECEIPT_OVERDUE` or `REVIEW_OVERDUE`, see `automation/n8n/README.md`). The
receiving coordinators of the destination, who have to act, see the pending and overdue referrals
of their facility in their own list (below); the live alert over MQTT is the next part of MS-05.

## The list of the receiving coordinator (FR-028)

`GET /api/v1/tracking/pending` answers the referrals that wait for the facility of the caller:
`SUBMITTED` (waits for the receipt) and `RECEIVED` (waits for the review), the earliest deadline
first, so every overdue referral comes before the ones still in time. It is the query side of
CQRS: it reads `referral_tracking` and never asks MS-03.

- **Who.** Only the role `RECEIVING_COORDINATOR` (401 without a valid token of Keycloak, 403 with
  another role). The token is checked locally, as in MS-03 and MS-09.
- **Which facility.** Only the `facility_id` claim of the token, which Keycloak reads from the
  directory; there is no parameter, so a coordinator never sees another facility. A token without
  it answers 403.
- **Each line.** Referral id, stage, waiting since, deadline, elapsed hours, overdue yes or no,
  origin facility. No patient data. The deadline comes from the same `DeadlinePolicy` as the
  alerts, so the list and the alerts always agree. At most 200 lines.

The list is kept by MS-05, so a coordinator who was not connected still finds every overdue
referral when they come back. The web client shows it in the screen "Pending and overdue".

## Live alerts (MQTT)

While a receiving coordinator has "Pending and overdue" open, an alert that passed its deadline
appears at once, without reloading, and the list reloads itself. It travels by the MQTT plugin of
RabbitMQ; the browser uses Web MQTT (MQTT over WebSocket, `/mqtt` behind the proxy of the web
client).

- **Channel.** `meditrack/deadlines/escalations/{destination facility}`, QoS 1. The message has the
  event id, the referral id, the stage, the deadline and the hours overdue: no patient data.
- **Publisher.** After Kafka confirms `DeadlineExceeded`, `AlertFanOut` publishes the live alert
  with the own RabbitMQ user of MS-05 (`ms05-mqtt`), which may only write on those channels. Kafka
  decides: if Kafka fails, the alert stays pending; if only MQTT fails, it is logged
  (`live_alert_failed`) and the alert counts as sent, because the list shows it anyway. MQTT is one
  more adapter of the `AlertPublisher` port, so the core did not change.
- **Who may read.** The coordinator connects with the id of their facility as the user name and
  their Keycloak token as the password. RabbitMQ checks its own users first and asks MS-05 about
  anyone else (HTTP authorization backend, `POST /internal/v1/mqtt/{user,vhost,resource,topic}`,
  answers `allow` or `deny`). MS-05 allows only a valid token with the role
  `RECEIVING_COORDINATOR` whose `facility_id` is that user name, a client id that starts with
  `{facility}.`, and reading the channel of that facility; never another facility, a wildcard or a
  publication. Denials are logged as `mqtt_access_denied` (never the token).
- **Why MS-05 and not RabbitMQ itself.** The OAuth 2.0 plugin of RabbitMQ refuses to download the
  keys of Keycloak over http (it demands https), and Keycloak runs on http inside the local and CI
  networks. Asking MS-05 keeps the rule "each coordinator reads only their facility" in the service
  that owns the deadlines, with the same token check as the list, and needs no copy of the keys.
- **Internal only.** The proxy of the web client answers 403 to `/internal/`, and the load
  balancer has no route to it.

Watch the channel of Hospital B from a terminal (Git Bash, local compose running with the profile
`keycloak`; the desktop client is the one with the password grant). The password is typed, never
written in the command:

```bash
read -rs -p 'Password of recvcoord01: ' PW; echo
TOKEN=$(curl -s -d grant_type=password -d client_id=meditrack-desktop -d username=recvcoord01 \
    --data-urlencode "password=$PW" http://localhost:8180/realms/meditrack/protocol/openid-connect/token \
    | sed -E 's/.*"access_token":"([^"]+)".*/\1/'); unset PW
docker run --rm --network meditrack_default eclipse-mosquitto:2 mosquitto_sub -h rabbitmq -p 1883 \
    -i hospital-b.terminal -u hospital-b -P "$TOKEN" -q 1 -t meditrack/deadlines/escalations/hospital-b -v
```

Each alert of Hospital B prints one line (the topic and the JSON message). With
`-t meditrack/deadlines/escalations/hospital-c` the subscription is denied, and MS-05 logs
`mqtt_access_denied`.

## What is kept, and what is not

One row per referral in `referral_tracking`, the read model of MS-05 (CQRS: MS-03 owns the
referral, this table is only built from its events and can be rebuilt by reading the topic again).

| Column | Comes from |
| --- | --- |
| `referral_id`, `version`, `stage` | `referral_id`, `version` and `status` of the payload |
| `waiting_since` | `timestamp_utc` of the envelope: when the referral entered the stage |
| `origin_facility_id`, `destination_facility_id` | The payload; the destination gets the alert later |
| `last_event_id`, `correlation_id` | The envelope, to follow the referral in the logs of MS-03 |

It also keeps `physician_subject`, the physician who sent the referral, so the alert can warn them.
**No clinical data**: the summary, the reason and the patient id of the payload are never read
(LOPDP).

## The alert: once, and never lost

Every minute (`DEADLINE_CHECK_EVERY`) the check runs two steps:

1. **Raise.** For each waiting stage, the referrals past their limit get a row in
   `deadline_alerts`. The unique key `(referral_id, version, stage)` keeps one alert however many
   checks run, also on two replicas at the same time (`INSERT ... ON CONFLICT DO NOTHING`). A new
   alert only comes with a new stage (received, but not reviewed in time) or a resubmission.
2. **Send (a small outbox).** The alerts not sent yet are booked for 30 seconds with one
   `UPDATE ... FOR UPDATE SKIP LOCKED` statement, so two replicas never take the same one, and
   are published to `meditrack.deadlines.v1` (key = referral id, all replicas confirm). If Kafka
   fails, they stay pending and the next check sends them, always with the same `event_id`, so a
   receiver that sees a copy can ignore it.

The event follows the contract [`events/deadline-exceeded.schema.json`](events/deadline-exceeded.schema.json):
the same envelope fields as the events of MS-03, and a payload with ids and times only (stage,
waiting since, deadline, hours overdue, facilities, physician). No patient data, no free text.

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
| `domain` | `Stage`, `TrackedReferral` (which state is newer), `DeadlinePolicy` (the limit of each stage), `DeadlineAlert`, `PendingReferral` (a line of the list, overdue or not), `AlertChannel` (the live channel of a facility) and `AlertReader` (who may read it). No framework |
| `ports.in` | `TrackReferral`, `CheckDeadlines`, `ListPendingReferrals` and `AuthorizeLiveAlerts`, the four use cases |
| `ports.out` | `ReferralTrackingStore`, `DeadlineAlerts` (the outbox) and `AlertPublisher` (where an alert is sent) |
| `application` | `TrackReferralService`, `CheckDeadlinesService`, `ListPendingReferralsService` and `AuthorizeLiveAlertsService`, only with the domain and the ports |
| `adapters.messaging` | The Kafka consumer of MS-03; `AlertFanOut`, which sends `DeadlineExceeded` with `KafkaAlertPublisher` and then the live alert with `MqttAlertPublisher` |
| `adapters.persistence` | The PostgreSQL stores of the view and of the alerts |
| `adapters.scheduling` | The timer of the deadline check |
| `adapters.web` | `PendingReferralsController`, the list of the receiving coordinators, and `BrokerAccessController`, the answers to RabbitMQ about the live alerts |
| `adapters.security` | The check of the tokens of Keycloak and who may call the list |

`AlertPublisher` is a port on purpose: a second channel, such as MQTT, is one more adapter, and
the deadline rule does not change.

## Run

The service needs its PostgreSQL database and Kafka. The simplest way is the local compose, from
the repository root in Git Bash (see [`deploy/compose/README.md`](../../deploy/compose/README.md)):

```bash
export MS05_DB_PASSWORD='<choose one>'
./gradlew :services:ms05-tracking:bootJar
docker compose -f deploy/compose/compose.yml up -d --build --wait postgres-ms05 kafka kafka-init ms05
curl http://localhost:8085/actuator/health
```

Expected response: `"status":"UP"`. Then each action on a referral in MS-03 updates its row, and
the alerts appear once their limit passes (export `MS05_DEADLINE_SUBMITTED=2m` before the start to
see one in a demo):

```bash
docker compose -f deploy/compose/compose.yml exec postgres-ms05 \
    psql -U ms05 -d ms05 -c "SELECT referral_id, version, stage, waiting_since FROM referral_tracking ORDER BY updated_at"
docker compose -f deploy/compose/compose.yml exec postgres-ms05 \
    psql -U ms05 -d ms05 -c "SELECT referral_id, stage, deadline, published_at FROM deadline_alerts ORDER BY raised_at"
```

## Build and test

```bash
./gradlew :services:ms05-tracking:build
```

The functional tests use a temporary PostgreSQL and a temporary Kafka (Testcontainers), so Docker
must be running.

| Test | Checks |
| --- | --- |
| `HexagonalArchitectureTest` | The core (domain, ports, application) knows no adapter, no Spring, no Kafka and no SQL |
| `TrackReferralServiceTest` | The same event twice changes nothing; an older event does not overwrite a newer stage, and a resubmission (version 2) does |
| `ReferralEventConsumerTest` | Against Kafka and PostgreSQL: a submitted then received referral is kept as `RECEIVED` since the receipt; a broken message and the overdue alert do not hold back the next events |
| `CheckDeadlinesServiceTest` | With 72 hours per stage: a referral received in time but not reviewed gets one alert for `RECEIVED`; one handled in time gets none; an alert that Kafka did not take is sent once at the next check, with the same event id |
| `DeadlineExceededFlowTest` | Against Kafka and PostgreSQL: a referral not received in time produces exactly one `DeadlineExceeded`, although the check runs every half second, and it has no patient data |
| `BrokerAccessApiTest` | With signed test tokens, asked as RabbitMQ asks: a coordinator connects only in the name of their own facility (not another one, not with the client id of another one, not with another role or a false token) and reads only its channel (not another facility, a wildcard or a publication) |
| `AlertFanOutTest` | Kafka decides: if only MQTT fails the alert counts as sent; if Kafka fails it stays pending and no live alert goes out |
| `PendingReferralsApiTest` | Against PostgreSQL, with signed test tokens: a receiving coordinator sees only the referrals that wait for their facility; an overdue one is marked and listed first; another role, or a token without a facility, gets 403 |

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8085` | HTTP port of the service (`/actuator/health` and the list) |
| `DB_URL` | `jdbc:postgresql://localhost:5438/ms05` | Own PostgreSQL database |
| `DB_USERNAME` | `ms05` | Own database user |
| `DB_PASSWORD` | empty | Password of that user; never commit it |
| `KAFKA_BOOTSTRAP_SERVERS` | empty | Kafka; empty = the service starts but follows nothing |
| `TRACKING_GROUP_ID` | `meditrack-ms05-tracking` | Consumer group of the service |
| `REFERRALS_TOPIC` | `meditrack.referrals.v1` | Topic of the referral events of MS-03 |
| `DEADLINES_TOPIC` | `meditrack.deadlines.v1` | Topic where `DeadlineExceeded` is published |
| `DEADLINE_SUBMITTED` | `72h` | Limit to confirm the receipt |
| `DEADLINE_RECEIVED` | `72h` | Limit to accept or return a received referral |
| `DEADLINE_CHECK_EVERY` | `1m` | Pause between two deadline checks |
| `KEYCLOAK_JWKS_URI` | `http://localhost:8180/realms/meditrack/protocol/openid-connect/certs` | Public keys of the realm of Keycloak |
| `KEYCLOAK_ISSUER` | `http://localhost:8180/realms/meditrack` | Expected `iss` of the tokens (the realm as the clients see it) |
| `JWT_AUDIENCE` | `meditrack-api` | Value the `aud` claim must contain |
| `MQTT_URL` | empty | MQTT of RabbitMQ for the live alerts, for example `tcp://rabbitmq:1883`; empty = no live alerts |
| `MQTT_USERNAME` | `ms05-mqtt` | Own RabbitMQ user of MS-05; it may only publish on the alert channels |
| `MQTT_PASSWORD` | empty | Its password; never commit it |
| `MQTT_VHOST` | `meditrack` | The only virtual host a coordinator may use |
| `MEDITRACK_CORS_ALLOWED_ORIGINS` | the local web client and the desktop client | Browsers that may call the list |
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

The database has a time budget: 3 seconds to connect and 5 seconds per statement.
