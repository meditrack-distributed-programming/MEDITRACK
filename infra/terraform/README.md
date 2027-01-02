# Infrastructure (Terraform)

```text
Internet ─▶ Cloudflare domain ─▶ S3 website (web client)
Internet ─▶ API Gateway ─▶ VPC Link ─▶ internal ALB ─▶ ECS Fargate: MS-01, MS-02, MS-03, MS-05,
                                                         MS-06, MS-09, MS-11, Keycloak (private)
                                                         ─▶ RDS PostgreSQL (one database per service), DynamoDB
Private hosts: directory (Samba AD), n8n, broker (Kafka, RabbitMQ, OpenSearch)
Public: NAT gateways, bastion (SSH only)
```

| Folder | Content |
| --- | --- |
| `modules/stack` | One complete environment, built from the modules below |
| `modules/network`, `bastion`, `docker-host` | VPC, subnets, NAT; SSH entry; private hosts |
| `modules/load-balancer`, `api-gateway` | Single public entry and path routing |
| `modules/ecs-service`, `ecr` | One microservice with auto scaling; image repositories |
| `modules/database`, `notifications-table`, `static-web` | Data and website |
| `envs/qa`, `envs/prod` | The values of each environment |

## QA and production are different

| | QA | Production |
| --- | --- | --- |
| AWS account | Its own Learner Lab | Another Learner Lab |
| Region / network | us-east-1, `10.10.0.0/16` | us-east-1, `10.20.0.0/16` |
| Availability zones / NAT gateways | 2 / 1 | 3 / 3 |
| Task size, tasks | 0.5 vCPU 1 GB, 1 to 2 | 1 vCPU 2 GB, 2 to 6 |
| Database | `db.t3.micro`, one zone | `db.t3.medium`, Multi-AZ, 7 days of backups |
| Directory and n8n hosts | `t3.small` | `t3.medium` |
| Broker host (Kafka, RabbitMQ, OpenSearch) | `t3.medium` | `t3.large` |
| Bastion address | changes | fixed (Elastic IP) |
| API throttling | 200 requests/s | 1000 requests/s |
| Data protection, cluster metrics, logs | off, off, 3 days | on, on, 30 days |

## Message brokers and OpenSearch

The Learner Lab does not allow Amazon MSK or Amazon OpenSearch Service (the lab role is denied
`kafka:ListClustersV2` and `es:ListDomainNames`), so Kafka, RabbitMQ and OpenSearch run as
containers on one private host, `broker.meditrack.local`. Its security group opens each port
only to the service that uses it:

| Port | Broker | Who reaches it |
| --- | --- | --- |
| 9092 | Kafka, events of MS-03 and alerts of MS-05 | MS-03 tasks (publish), MS-05 tasks (deadlines), MS-09 tasks (audit trail), n8n host |
| 5672 | RabbitMQ (AMQP), work queue of n8n | n8n host |
| 1883 | RabbitMQ (MQTT), live deadline alerts | MS-05 tasks (publish) |
| 9200 | OpenSearch, read model of MS-03 | MS-03 tasks |

SSH only from the bastion; the RabbitMQ console listens only on the host (Session Manager port
forwarding). Limits: one host, no high availability and no replication; Kafka and OpenSearch
use no TLS inside the VPC and OpenSearch runs without its security plugin, which the security
group compensates. RabbitMQ asks MS-05 who may read the live alerts through the internal load
balancer (`/internal/v1/mqtt/*`, never published by API Gateway); the pipeline passes its address
to `deploy-broker.sh`, which writes it into `deploy/compose/rabbitmq-mqtt.conf`.

## Use

The `deploy` workflow runs Terraform (see `deploy/aws/README.md`). To check the code locally:

```bash
terraform fmt -check -recursive infra/terraform
terraform -chdir=infra/terraform/envs/qa init -backend=false
terraform -chdir=infra/terraform/envs/qa validate
```

The state is in the bucket `meditrack-tfstate-<env>-<account>`, which
`infra/scripts/ensure-buckets.sh` creates with the AWS CLI. After each apply the workflow also
copies it under `backups/`. `terraform output` prints the VPC, subnets, load balancer, target
groups, security groups, instance addresses and instance count.

## The microservices and Keycloak

| Service | Port | Public routes (API Gateway) | Data |
| --- | --- | --- | --- |
| MS-01 identity | 8081 | `/api/v1/auth/*` | database `ms01`, as the RDS administrator |
| MS-02 facilities | 8082 | `/api/v1/facilities*` | database `ms02`, user `ms02` |
| MS-03 referrals | 8083 | `/api/v1/referrals*` | database `ms03`, user `ms03` |
| MS-05 tracking | 8085 | `/api/v1/tracking/*` (receiving coordinators) | database `ms05`, user `ms05` |
| MS-06 notifications | 8086 | `/api/v1/notifications*` | DynamoDB table |
| MS-09 audit | 8089 | `/api/v1/audit` (auditors and administrators) | database `ms09`, user `ms09` (add and read only) |
| MS-11 patients | 8091 | `/api/v1/patients/*` | database `ms11`, user `ms11` |
| Keycloak (sign-in, tokens) | 8080 | `/realms/*`, `/resources/*` | database `keycloak`, user `keycloak` |

Keycloak signs people in against the directory and issues the tokens. The issuer of the tokens is
the API Gateway address; MS-02, MS-03, MS-05, MS-06, MS-09 and MS-11 read the keys of Keycloak inside the network,
through the load balancer. Its administration console (`/admin`) is not published. Keycloak
keeps a fixed number of tasks, larger in production:

| | QA | Production |
| --- | --- | --- |
| Tasks | 1 | 2 in different zones, one cluster (sessions shared, they find each other through the database) |
| CPU / memory per task | 0.5 vCPU / 1 GB | 1 vCPU / 2 GB |

The realm is imported only when the database has no realm yet. A change of the realm file reaches
an environment that already has one only after its database is recreated.

MS-01, MS-02, MS-03, MS-05, MS-09, MS-11 and Keycloak share one RDS instance (one instance is what the Learner Lab
budget allows), each with its own database and user. Their task security groups may reach the
server; what a service can open inside it is decided by its user. `infra/scripts/create-service-databases.sh`
creates the users and databases, closes the databases to every other user and proves it: each
service opens its own database and none can open another. The user names and passwords are in the
secrets `meditrack-<env>/ms02-database`, `meditrack-<env>/ms03-database`, `meditrack-<env>/ms05-database`,
`meditrack-<env>/ms09-database`,
`meditrack-<env>/ms11-database` and `meditrack-<env>/keycloak-database`. MS-03 asks MS-02 for the
facilities through the internal load balancer, with the token of the caller.

MS-09 reads the events of MS-03 from Kafka (`broker.meditrack.local:9092`, consumer group
`meditrack-ms09-audit`) and keeps the audit trail in `ms09`. Its first migration takes UPDATE,
DELETE and TRUNCATE on the trail away from its own user and adds a trigger that rejects them, so
the user can only add and read. QA runs one task; production runs two in different zones, and
only one of them reads each partition of the topic. The smoke test checks that `/api/v1/audit`
answers 401 without a token.

MS-05 reads the same events with its own consumer group, keeps the stage of each referral in
`ms05` and, when a stage waits longer than its deadline, publishes `DeadlineExceeded` to Kafka
(`meditrack.deadlines.v1`, read by n8n and MS-09) and the live alert to MQTT with the user
`ms05-mqtt` (secret `meditrack-<env>/ms05-mqtt`; it may only publish the alerts). The deadlines
come from the variable `deadlines`: 72 hours per stage in production (IESS), 2 minutes for the
receipt and 5 for the review in QA, so the alert can be shown during a demonstration. The old
overdue detector of MS-03 is off (`RECEIPT_OVERDUE_ENABLED=false`), so the physician is never
warned twice. With two tasks in production, `FOR UPDATE SKIP LOCKED` gives each overdue stage to
one task only. The smoke test checks that `/api/v1/tracking/pending` answers 401 without a token
and that `/internal/v1/mqtt/user` is not published.

When a patient registers, MS-01 creates the profile in MS-11 through the internal load balancer
(`MS11_URL`, route `/internal/v1/patients/*`), with the token in `meditrack-<env>/ms11-internal`
(US-63). The load balancer routes that path, but API Gateway does not publish it: from the
internet it answers 404, and the smoke test of the deployment checks it.

## Adding a microservice

Add one entry to `services` (port, routes and health path), `settings` and `public_routes` in `modules/stack/main.tf`, its
repository in `modules/ecr`, and its image in the build step of `.github/workflows/deploy.yml`.
If it has its own database, also add its secret in `modules/stack/main.tf`, its seed in
`infra/scripts/seed-secrets.sh` and its name in `create-service-databases.sh`.
