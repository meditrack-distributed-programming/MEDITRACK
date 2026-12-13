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
| MS-01 and MS-06 | ECS Fargate in private subnets | `infra/terraform/modules/ecs-service` |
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
| `meditrack-<env>/signing-key`, `/automation`, `/ms02-database`, `/ms03-database`, `/broker` | `infra/scripts/seed-secrets.sh`, once; the database users are created from them by `infra/scripts/create-service-databases.sh`, which the workflow runs on the bastion before the services start |
| `meditrack-<env>/directory` | `directory/deploy-directory.sh`, from the directory |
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
  RabbitMQ.
