# MEDITRACK

MediTrack is a distributed platform for the administrative tracking of medical referrals (traumatology). It uses synthetic data only and is developed for the Distributed Programming course at Universidad Central del Ecuador.

## What works today (Sprint 2)

| Part | What it does |
| --- | --- |
| **MS-01 Identity and Access** (`services/ms01-identity`) | Sign-in against Active Directory over LDAPS, RS256 access tokens with roles and full name, JWKS, service tokens for automation (OAuth 2.0 client credentials), patient self-registration with email verification and a transactional outbox |
| **MS-06 Notifications** (`services/ms06-notifications`) | Inbox of the signed-in person (list, pages, mark as read) on DynamoDB, and idempotent creation of notices for services (`Idempotency-Key`) |
| **n8n** (`automation/n8n`) | Verification and welcome emails of patients through the Gmail API, and the welcome notice in MS-06 |
| **Clients** (`clients/`) | Web (React), desktop (Electron) and Android (Capacitor): home, sign-in, patient registration and inbox, in English and Spanish |
| **CI/CD** (`.github/workflows/ci.yml`) | JUnit tests of both services, Vitest and Playwright tests of the web client, JMeter load test of the running system, and deployment to AWS |
| **Infrastructure** (`infra/terraform`) | QA and production on AWS: network, application host, RDS, DynamoDB, ECR, load balancers and API Gateway |

## Technology

Java 21, Spring Boot 4 and Gradle; PostgreSQL 17 and Amazon DynamoDB; Samba Active Directory; React 19, TypeScript and Vite; Electron and Capacitor; n8n; Docker and Docker Compose; Terraform on AWS; GitHub Actions with JUnit, Vitest, Playwright and Apache JMeter.

## Repository layout

```text
.
├── services/
│   ├── ms01-identity/            Identity and Access (hexagonal architecture)
│   └── ms06-notifications/       Notifications (layered architecture)
├── clients/
│   ├── web/                      React web client and its Nginx image
│   ├── mobile/                   Capacitor Android client
│   └── desktop/                  Electron desktop client
├── automation/n8n/               n8n workflows (JSON, no credentials) and local run script
├── tests/load/                   JMeter load test of the running system
├── deploy/
│   ├── compose/                  Local environment: directory, databases, n8n
│   ├── samba-ad/                 Active Directory compatible directory (image and scripts)
│   ├── ci/                       System started by the load test of the pipeline
│   ├── aws/                      Containers and deploy script of the AWS hosts
│   └── rabbitmq/                 Broker definitions (Sprint 3)
├── infra/terraform/
│   ├── bootstrap/                Bucket of the Terraform state
│   ├── modules/                  Reusable modules
│   └── envs/                     qa (us-east-1) and prod
├── contracts/                    Message and API contracts (Sprint 3)
├── tools/                        Synthetic event producers (Sprint 3)
├── docs/                         Project documentation
└── .github/                      CI/CD workflows, code owners, pull request template
```

Each folder has its own README with commands and details.

## Run it on this computer

Requirements: JDK 21, Node.js 22, Docker Desktop and Git Bash.

```bash
# Directory, databases, n8n, MS-06 and MS-01 (see automation/n8n/README.md for the one-time setup)
bash automation/n8n/run-local.sh

# In a second terminal: the web client at http://localhost:5173
cd clients/web && npm ci && npm run dev
```

Tests:

```bash
./gradlew :services:ms01-identity:test :services:ms06-notifications:test   # JUnit (needs Docker)
cd clients/web && npm test && npx playwright test                            # Vitest and Playwright
bash tests/load/run-load-test.sh                                             # JMeter (needs Docker)
```

## CI/CD

```text
pull request ─▶ ms01-tests · ms06-tests · web-unit-tests ─▶ web-e2e-tests · load-tests
merge into qa   ─▶ the same tests ─▶ deploy to QA
merge into main ─▶ the same tests ─▶ deploy to production (after the instructor approves the pull request)
```

The deployment builds the images, pushes them to Amazon ECR and starts them on the host through AWS Systems Manager; see `deploy/aws/README.md`.

## Branching rules

| Branch | Purpose |
| --- | --- |
| `dev` | Integration of finished work for the current sprint |
| `qa` | QA environment; receives pull requests from `dev`, which must pass every test |
| `main` | Production; receives pull requests from `qa`, approved by the instructor |

Never push directly to `dev`, `qa` or `main`.

Short-lived branches use this format:

```text
<type>/MED-<issue-number>-<scope>-<short-description>
```

- Types: `feature`, `fix`, `refactor`, `test`, `docs`, `infra`, `ci`, `chore`, `spike`, `hotfix`. Release branches use `release/vX.Y.Z`.
- Use the Jira sub-task key; use the story key only when the branch covers the whole story.
- Lowercase ASCII, words separated by hyphens, at most 60 characters.
- Branch from `dev` (from `main` only for `hotfix/`) and delete the branch after merge.
- Example: `feature/MED-44-ms01-login-endpoint`

Scopes: `ms01` to `ms12`, `web`, `mobile`, `desktop`, `n8n`, `tools`, `contracts`, `infra`, `deploy`, `ci`, `docs`, `repo`.

## Commit rules

Commits follow [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/):

```text
feat(ms01): add ldaps login endpoint with rs256 tokens

Refs: MED-44
```

- Types: `feat`, `fix`, `perf`, `refactor`, `test`, `docs`, `build`, `ci`, `style`, `chore`, `revert`. Infrastructure changes use `build(infra)`.
- The scope is mandatory.
- Subject in imperative mood, lowercase, no final period; header of at most 72 characters.
- Every commit has a `Refs: MED-<n>` footer.
- One logical change per commit.
- Never commit `.env` files, Terraform state, keys, certificates or n8n credentials.

## Pull requests

- Feature work targets `dev` and is merged with a merge commit.
- The title is a Conventional Commit header with the Jira key, for example `feat(ms01): add ldaps login endpoint [MED-44]`.
- Required checks: commitlint, branch name, pull request title, and the tests of the `ci` workflow.
