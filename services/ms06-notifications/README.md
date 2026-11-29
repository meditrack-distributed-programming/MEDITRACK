# MS-06 Notifications

Spring Boot service (Java 21, hexagonal architecture) for the notification inbox of MediTrack. It owns
its database, a table of Amazon DynamoDB, and identifies callers with the tokens of MS-01.

> Status: the module and its table are ready. Only the health endpoint is available; the inbox and the
> creation of notices are added by the next tasks.

## Run

The service needs its table. From the repository root, in Git Bash:

```bash
docker compose -f deploy/compose/docker-compose.yml up -d --wait dynamodb-local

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
| `LOG_FORMAT` | `logstash` | Format of the structured logs |

In AWS no access key is configured: the SDK takes temporary credentials from the role of the EC2
instance (`LabInstanceProfile`).

Every DynamoDB call has a limit of 2 seconds per attempt and 5 seconds in total, retries included.

## Data model

One table, `meditrack_notifications`, with on-demand capacity:

| Key | Content |
| --- | --- |
| `recipient_id` (partition) | Subject (`sub`) of the MS-01 token of the recipient |
| `item_key` (sort) | `notice#<id>` for a notice, `dedupe#<key>` for a duplicate guard |

All the notices of a person are in the same partition, so the inbox is read with one query. The
notice identifier is time ordered, so the newest notices come first. A duplicate guard is written in
the same transaction as its notice, so a repeated request never creates a second notice.

The table is created by `NoticeTable` in DynamoDB Local and by the Terraform module
`infra/terraform/modules/notifications-table` in AWS. Both define the same keys.

## Package layout

Base package: `ec.edu.uce.meditrack.notifications`.

| Package | Responsibility |
| --- | --- |
| `domain` | Business model and rules, plain Java |
| `application` | Use cases |
| `ports.in` | Operations offered by the service |
| `ports.out` | Needs from external systems |
| `adapters.web` | REST endpoints and HTTP security |
| `adapters.dynamodb` | DynamoDB storage |

Dependencies point inwards. `HexagonalArchitectureTest` fails the build when the core depends on an
adapter, on Spring or on the AWS SDK.

## Security

Only `/actuator/health` and its probes are public. Every other path returns `401` until it is opened
explicitly.
