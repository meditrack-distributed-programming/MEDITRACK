# Deployment on AWS

How a version reaches QA (`qa` branch) and production (`main` branch).

```text
pull request ─▶ ci: lint, build ─▶ unit, functional, end-to-end, usability, load, stress
push to qa or main ─▶ ci: the same tests ─▶ deploy.yml
    buckets (AWS CLI) ─▶ Terraform (new or update, decided by the state in S3)
    ─▶ images that changed to Amazon ECR ─▶ ECS Fargate services
    ─▶ directory, broker and n8n hosts (Systems Manager) ─▶ website to S3 ─▶ smoke test
    ─▶ Windows installer and Android APK to S3
```

| Part | Where it runs | Folder |
| --- | --- | --- |
| MS-01, MS-02, MS-03, MS-05, MS-06, MS-09, MS-11 and Keycloak | ECS Fargate in private subnets | `infra/terraform/modules/ecs-service`; the image of Keycloak is built from `deploy/keycloak` |
| Web client | Amazon S3 website | `infra/terraform/modules/static-web` |
| Directory (Samba AD) | Private EC2 host | `directory/` |
| n8n | Private EC2 host | `n8n/` |
| Kafka, RabbitMQ and OpenSearch | Private EC2 host `broker.meditrack.local` | `broker/`, with the RabbitMQ files of `deploy/compose` |

Run by hand, the `deploy` workflow only redeploys QA. Production is deployed only from `main`.

## Secrets

Nothing secret is in Git, in the images, in the workflows or in the Terraform state: Terraform
creates the secrets empty.

| Secret | Who writes it |
| --- | --- |
| Database administrator | Amazon RDS |
| `meditrack-<env>/automation`, `/broker`, `/keycloak` (administrator), `/ms02-database`, `/ms03-database`, `/ms05-database`, `/ms09-database`, `/ms11-database`, `/keycloak-database` | `infra/scripts/seed-secrets.sh`, once; the database users are created from them by `infra/scripts/create-service-databases.sh`, which the workflow runs on the bastion before the services start |
| `meditrack-<env>/ms11-internal` | `infra/scripts/seed-secrets.sh`, once: the token that MS-01 sends to `/internal/v1/patients` of MS-11 when a patient registers (US-63); both services read it |
| `meditrack-<env>/ms05-mqtt` | `infra/scripts/seed-secrets.sh`, once: the RabbitMQ user with which MS-05 publishes the live alerts; `broker/deploy-broker.sh` creates the user from it |
| `meditrack-<env>/synthetic-users` | `infra/scripts/seed-secrets.sh`, from `SYNTHETIC_USERS_SECRET` of the GitHub environment, each time it changes |
| `meditrack-<env>/directory` | `directory/deploy-directory.sh`, from the directory: certificate authority, registration account (MS-01) and read-only account `svc-keycloak` (Keycloak) |
| AWS credentials of GitHub Actions | Secrets of the GitHub environment |

## GitHub settings of each environment (`qa`, `production`)

| Name | Kind | Value |
| --- | --- | --- |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN` | secret | AWS Details of the Learner Lab of this environment; renew them each session |
| `AWS_ACCOUNT_ID` | variable | The 12-digit account of this environment's Learner Lab; the jobs stop if the credentials belong to another account |
| `ADMIN_CIDR` | variable | Your public IP with `/32`, for SSH to the bastion |
| `SSH_PUBLIC_KEY` | variable | Public half of your SSH key |
| `WEB_DOMAIN` | variable | Domain assigned by the instructor (empty until then) |
| `ALERT_EMAIL` | variable | Address for the automation errors |
| `SYNTHETIC_USERS_SECRET` | secret | Optional. Any long random text (`openssl rand -hex 32`); the synthetic users keep the same passwords after a lab restart. Different in QA and production |

## One region, two accounts

QA and production are in `us-east-1`, each one in its **own Learner Lab account**: the credentials
and `AWS_ACCOUNT_ID` of the `qa` environment come from one lab, the ones of `production` from another.
Nothing is shared between them: every bucket (Terraform state, artifacts, website) is named with the
account id, so each account has its own state.

To set up an environment:

1. Start its Learner Lab and open **AWS Details**.
2. Run `aws sts get-caller-identity --query Account --output text` with those credentials. The result
   is the account id.
3. In GitHub, **Settings → Environments → qa** (or **production**), save the three credentials as
   secrets and the account id as the variable `AWS_ACCOUNT_ID`.
4. When a lab is reset or replaced, repeat the steps: the new account id replaces the old one.

Every job of `deploy` and `destroy` runs `infra/scripts/assert-account.sh` right after loading the
credentials. If the session belongs to another account, or `AWS_ACCOUNT_ID` is empty, the job stops
before touching anything.

## Keycloak

Keycloak is published by the same API Gateway as the services, so every client uses one address:

| What | Address |
| --- | --- |
| Sign-in page and tokens (issuer) | `<api endpoint>/realms/meditrack` |
| Keys read by MS-02, MS-03, MS-05, MS-06, MS-09 and MS-11 | `http://<internal load balancer>/realms/meditrack/protocol/openid-connect/certs` |
| Token of n8n (client `meditrack-n8n`) | `http://<internal load balancer>/realms/meditrack/protocol/openid-connect/token` |

The web client, the Windows installer and the APK are built with `VITE_KEYCLOAK_URL` set to the
API Gateway address. The smoke test checks that the realm answers and that its issuer is that
address. Before Keycloak starts, the workflow creates its database (`create-service-databases.sh`)
and the directory publishes the password of `svc-keycloak`.

Limits: the administration console is not published, and the realm is imported only when its
database is empty. A change of `deploy/keycloak/realm` reaches an existing environment only after
the database `keycloak` is recreated.

## Live deadline alerts (MQTT)

MS-05 publishes each alert to the MQTT plugin of RabbitMQ on the broker host
(`meditrack/deadlines/escalations/<facility>`). RabbitMQ lets a receiving coordinator read only
the alerts of their own facility: it asks MS-05 through the internal load balancer. API Gateway
carries no WebSocket, so in AWS the browser does not listen live: the "Pending and overdue" screen
shows the list kept by MS-05, and the live banner exists in the local environment and in the
end-to-end test of the pipeline. To see the alerts of QA arrive, open a shell on the broker host
with Session Manager and subscribe as a receiving coordinator (the password is read without
showing it and the token is never printed):

```bash
aws ssm start-session --target <broker instance id>
read -rs -p 'Password of recvcoord01: ' PASSWORD; echo
TOKEN=$(curl -s "http://<internal load balancer>/realms/meditrack/protocol/openid-connect/token" \
  -d grant_type=password -d client_id=meditrack-desktop -d username=recvcoord01 \
  --data-urlencode "password=$PASSWORD" | python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])')
unset PASSWORD
sudo docker run --rm --network host eclipse-mosquitto:2 mosquitto_sub -h localhost -p 1883 \
  -u hospital-b -P "$TOKEN" -i hospital-b.check -q 1 -v -t 'meditrack/deadlines/escalations/hospital-b'
```

A referral sent to `hospital-b` that nobody receives shows up there about 2 minutes later.

## SSH through the bastion

```bash
ssh -J ec2-user@<bastion public IP> ec2-user@<private host IP>       # shell on a private host
ssh -L 5432:<database address>:5432 ec2-user@<bastion public IP>     # tunnel to PostgreSQL
ssh -L 5678:localhost:5678 -J ec2-user@<bastion public IP> ec2-user@<n8n IP>   # n8n editor
```

The addresses are the Terraform outputs, printed in the summary of the deployment.

## Destroying an environment

Run the `destroy` workflow by hand and write the environment name twice. The buckets stay.

## Limits

- n8n needs a one-time sign-in to Google after the first deployment (see `n8n/README.md`).
- The directory is one host: if it stops, new sign-ins answer 503 (circuit breaker) while
  signed-in users keep working until their token expires.
- The website itself is HTTP on S3; HTTPS comes from the Cloudflare domain.
- The brokers are one host without high availability. If it stops, MS-03 still writes every event
  to its outbox table first, so none is lost, and the jobs already queued stay on the disk of
  RabbitMQ. MS-09 resumes from the last event it recorded (its consumer group keeps the position),
  so the audit trail only arrives later. MS-05 resumes the same way; a live alert lost while
  RabbitMQ is down is only logged, because the alert on Kafka and the list of MS-05 keep it.
- Live alerts in the browser need a WebSocket address in front of RabbitMQ (an internet-facing
  load balancer with a certificate, and so a domain). Until then the web client in AWS shows the
  list only.
