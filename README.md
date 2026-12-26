# MEDITRACK

MediTrack is a distributed platform for the administrative tracking of medical referrals (traumatology). It uses synthetic data only and is developed for the Distributed Programming course at Universidad Central del Ecuador.

## What works today (Sprint 2)

| Part | What it does |
| --- | --- |
| **MS-01 Identity and Access** (`services/ms01-identity`) | Sign-in against Active Directory over LDAPS, RS256 access tokens with roles and full name, JWKS, service tokens for automation (OAuth 2.0 client credentials), patient self-registration with email verification and a transactional outbox |
| **MS-06 Notifications** (`services/ms06-notifications`) | Inbox of the signed-in person (list, pages, mark as read) on DynamoDB, and idempotent creation of notices for services (`Idempotency-Key`) |
| **n8n** (`automation/n8n`) | Verification and welcome emails of patients through the Gmail API, and the welcome notice in MS-06 |
| **Clients** (`clients/`) | Web (React), desktop (Electron) and Android (Capacitor): home, sign-in, patient registration and inbox, in English and Spanish |
| **CI/CD** (`.github/workflows`) | Lint, build, unit, functional, end-to-end, usability, load and stress tests; then deployment to AWS |
| **Infrastructure** (`infra/terraform`) | Separate QA and production on AWS: API Gateway, internal load balancer, ECS Fargate with auto scaling, bastion, RDS, DynamoDB, ECR and S3 |

## Technology

Java 21, Spring Boot 4 and Gradle; Turborepo and npm workspaces for the monorepo; PostgreSQL 17 and Amazon DynamoDB; Samba Active Directory; React 19, TypeScript and Vite; Electron and Capacitor; n8n; Docker and Docker Compose; Terraform on AWS; GitHub Actions with JUnit, Vitest, Playwright and Apache JMeter.

## Repository layout

```text
.
├── services/
│   ├── ms01-identity/            Identity and Access (hexagonal architecture)
│   └── ms06-notifications/       Notifications (layered architecture)
├── clients/
│   ├── web/                      React web client (published to S3)
│   ├── mobile/                   Capacitor Android client
│   └── desktop/                  Electron desktop client
├── automation/n8n/               n8n workflows (JSON, no credentials) and local run script
├── scripts/                      Helper that runs the Gradle wrapper from Turborepo
├── tests/                        Load (JMeter), stress (k6) and system tests, Postman collection of the API
├── deploy/
│   ├── compose/                  Local environment: directory, databases, n8n
│   ├── samba-ad/                 Active Directory compatible directory (image and scripts)
│   ├── ci/                       System started by the system tests of the pipeline
│   └── aws/                      Directory and n8n of the AWS hosts
├── infra/
│   ├── scripts/                  Buckets, secrets and remote commands of the deployment
│   └── terraform/                Modules, and the qa and prod environments (us-east-1, one AWS account each)
├── .github/                      CI/CD workflows, pull request template
├── package.json                  npm workspaces (clients and services) and the root scripts
├── turbo.json                    Turborepo tasks, cache inputs and outputs
└── settings.gradle               Gradle projects of the services
```

## Monorepo with Turborepo

The repository is one npm workspace (`clients/*` and `services/*`) with one `package-lock.json` in
the root. Turborepo runs the same task in every workspace, in dependency order, and keeps the result
in a local cache (`.turbo/`, not versioned). The Java services stay Gradle projects: their
`package.json` only calls the Gradle wrapper so Turborepo can run and cache them.

| Workspace | Type | Tasks |
| --- | --- | --- |
| `meditrack-web` | npm | `dev`, `build`, `lint`, `typecheck`, `test`, `test:ui`, `test:e2e` |
| `meditrack-desktop` | npm | `build` (copies the web build), `start`, `package`; depends on the web build |
| `meditrack-mobile` | npm | `sync`; depends on the web build |
| `meditrack-ms01-identity`, `meditrack-ms06-notifications` | Gradle | `build` (`bootJar`), `test` (no cache: it needs Docker) |

Run these from the root of the repository (Node.js 22 or later, `npm ci` once):

| Command | What it does |
| --- | --- |
| `npm ci` | Installs the dependencies of every workspace from the root lockfile |
| `npm run build` | Builds the web client, the desktop renderer and the service JARs |
| `npm run lint` · `npm run typecheck` | Static checks and types of the web client |
| `npm test` | Vitest of the web client and JUnit of both services (JUnit needs Docker) |
| `npm run test:ui` | Playwright UI and usability tests of the web client (services answered by the test) |
| `npm run test:e2e` | Playwright end-to-end tests: whole business flows; needs the system of `tests/system/run.sh` |
| `npm run dev:web` | Web client at <http://localhost:5173> |
| `npm run desktop` · `npm run desktop:package` | Opens the desktop client · writes the Windows program |
| `npm run mobile:sync` | Builds the web client and copies it into the Android project |
| `npx turbo run build --filter=meditrack-web` | One workspace only |

A second run with the same sources is answered from the cache (`FULL TURBO`). A change of a
`VITE_*` variable rebuilds the web client. The CI uses the same commands; see `.github/workflows/ci.yml`.

Each folder has its own README with commands and details.

## Run it on this computer

Requirements: JDK 21, Node.js 22, Docker Desktop and Git Bash.

```bash
# Directory, databases, n8n, MS-06 and MS-01 (see automation/n8n/README.md for the one-time setup)
bash automation/n8n/run-local.sh

# In a second terminal: the web client at http://localhost:5173
npm ci && npm run dev:web
```

Tests:

```bash
./gradlew :services:ms01-identity:test :services:ms06-notifications:test   # JUnit (needs Docker)
npx turbo run test --filter=meditrack-web                                    # Vitest
npm run test:ui                                                              # Playwright, UI and usability
bash tests/system/run.sh                                                     # Playwright, end-to-end flows
bash tests/load/run-load-test.sh                                             # JMeter (needs Docker)
bash tests/stress/run-stress-test.sh                                         # k6 (needs Docker)
bash tests/system/run.sh                                                     # Playwright, running system
```

## CI/CD

```text
pull request    ─▶ lint, build ─▶ unit · functional · end-to-end · usability · load · stress
merge into qa   ─▶ the same tests ─▶ deploy to QA
merge into main ─▶ the same tests ─▶ deploy to production (after the instructor approves the pull request)
```

| Tests | Tool | What they check |
| --- | --- | --- |
| Unit | JUnit, Vitest | One class or component, without containers |
| Functional | JUnit with `@Tag("functional")` and Testcontainers | A service with its real database and directory |
| End-to-end | Playwright | The web client against the running system |
| Usability | Playwright and axe | Accessibility, small screens and keyboard |
| Stress | k6 | A spike of 60 users; also runs by hand against QA |
| Load | JMeter | The running system; the manual `load-test` workflow sends 100 000 requests to AWS |

A part of the project that is not in a branch yet is skipped, so it can be delivered in several pull
requests: the tests of a service or of the web client start when its `package.json` and `Dockerfile`
arrive, so send those two in the last pull request of that part (`.github/scripts/delivered-parts.sh`).
The deployment runs only when everything is there.

The deployment builds only the images that changed; see `deploy/aws/README.md` and
`infra/terraform/README.md`.

### Releases (SemVer, git tag and changelog)

When the deployment to production succeeds (a push to `main` with every test green), the `release` job
of `ci.yml` runs `.github/workflows/release.yml`:

1. It computes the version of the whole system from the Conventional Commits since the last tag
   (`.github/scripts/release-version.sh`). The first release is `1.0.0`. A breaking change (`type!:` or a
   `BREAKING CHANGE:` footer) raises the major, `feat` raises the minor and anything else raises the patch.
2. It creates the tag `vX.Y.Z` on `main`, a checkpoint to go back to a stable version.
3. It publishes a GitHub Release with the changes, bug fixes, improvements and the Jira task of each change.

Running it again for the same commit releases the same version.

`CHANGELOG.md` has one section per release. To bring it in the pull request that goes to production, run
this on a branch from `dev` before promoting, and merge it like any other change:

```bash
bash .github/scripts/release-notes.sh --write
```

If the section of that version is in `CHANGELOG.md`, the release uses it; if not, the job writes the
notes from the commits. The images of QA and production are tagged apart: `qa-<commit>` and `prod-<commit>`.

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
