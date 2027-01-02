# Web client

React 19 + TypeScript + Vite. Home, sign-in, patient registration, the referral screens and the
notification inbox, in English and Spanish. People sign in on the page of Keycloak (realm
`meditrack`, client `meditrack-web`). It calls MS-01 (`/api/v1/auth/register`), MS-02 (`/api/v1/facilities`), MS-03 (`/api/v1/referrals`) and MS-06
(`/api/v1/notifications`). The same build is wrapped by the mobile and desktop clients.

## Referral screens

After signing in, a person with a role in the referral process opens on **Referrals**; the others on
the inbox. One screen serves four roles (`src/screens/Referrals.tsx`): a list with a search bar on
one side and the detail or a form on the other (on a phone the detail covers the list).

| Role | Title of the list | What the person can do |
| --- | --- | --- |
| Originating physician | My referrals | Send a referral, follow it, correct and resubmit a returned one |
| Receiving coordinator | Incoming referrals | Confirm receipt, accept, or return with a reason |
| Originating coordinator | Referrals of my facility | Close an accepted referral |
| Patient | My referrals | Read only: status, destination and timeline, without the summary or the reasons |

How it is built:

- `src/referrals/api.ts` and `types.ts` follow the two OpenAPI files (`services/ms03-referrals/openapi.yaml`,
  `services/ms02-facilities/openapi.yaml`). A change in a contract must be copied there.
- `permissions.ts` is the one place that says which action a role may take in each status; the
  buttons of the detail use it. The services decide in the end, so a wrong guess only shows or hides a button.
- Every list uses `GET /api/v1/referrals/search`: it has the same visibility as the plain list and the
  server applies the filter of the role first, so the client never decides who sees what. Typing waits
  300 ms before it searches. The search looks in the referral id, the patient code, the facility ids and
  the summary (not for a patient); the names of the facilities are shown but cannot be searched, because
  MS-03 keeps only ids.
- The names of the facilities come from MS-02. If it does not answer, the screens show the ids and the
  form cannot offer destinations.
- A command answers with the complete new state and the screen shows it at once. The list is read
  from the read model (CQRS), which catches up a moment later, so it is read again 1.5 seconds after a change.

## Commands

Node.js 22 or later. The dependencies are installed once from the root of the repository
(`npm ci`, one `package-lock.json` for every workspace). The commands below run in `clients/web`;
from the root, `npx turbo run <task> --filter=meditrack-web` runs the same task with the Turborepo cache.

| Command | What it does |
| --- | --- |
| `npm ci` (in the root) | Installs the exact dependencies of the root `package-lock.json` |
| `npm run dev` | Serves the app at <http://localhost:5173> |
| `npm run build` | Type-checks and writes the static site to `dist/` |
| `npm test` | Unit and component tests (Vitest, Testing Library) |
| `npx playwright install chromium` | Downloads the test browser, once |
| `npm run test:ui` | UI and usability tests (Playwright, services answered by the test), desktop and phone sizes |
| `npm run test:e2e` | End-to-end tests: whole business flows; needs the system that `tests/system/run.sh` starts |
| `npm run lint` | Static checks (Oxlint) |

## Service addresses

Fixed at build time; no secrets are involved. Without settings the local ports are used.

| Variable | Default | Use |
| --- | --- | --- |
| `VITE_API_BASE_URL` | not set | One gateway for every service (QA, production) |
| `VITE_IDENTITY_URL` | `http://localhost:8081` | MS-01 |
| `VITE_FACILITIES_URL` | `http://localhost:8082` | MS-02 |
| `VITE_REFERRALS_URL` | `http://localhost:8083` | MS-03 |
| `VITE_NOTIFICATIONS_URL` | `http://localhost:8086` | MS-06 |
| `VITE_PATIENTS_URL` | `http://localhost:8091` | MS-11 (the "My profile" screen of a patient) |
| `VITE_AUDIT_URL` | `http://localhost:8089` | MS-09 (the "Audit trail" screen of the auditors and the administrator) |
| `VITE_TRACKING_URL` | `http://localhost:8085` | MS-05 (the "Pending and overdue" screen of the receiving coordinators) |
| `VITE_MQTT_URL` | `ws://localhost:15675/ws`; with an empty `VITE_API_BASE_URL` (nginx of the image), `/mqtt` of the same address; with an API Gateway address, none: the screen shows the list only | Web MQTT of RabbitMQ: the live deadline alerts of "Pending and overdue" (`src/tracking/liveAlerts.ts`). The coordinator connects with the id of their facility and their token; RabbitMQ asks MS-05 whether to let them in |
| `VITE_KEYCLOAK_URL` | `http://localhost:8180` | Keycloak, as the browser reaches it (never through the gateway) |

The services must allow the origin of the page (`MEDITRACK_CORS_ALLOWED_ORIGINS`); by default they
allow `http://localhost:5173`, `http://localhost:4173` and the desktop client.

## Sign-in with Keycloak

The browser uses the authorization code flow with PKCE S256 (`src/oidc.ts`, `src/api.ts`):

1. "Sign in" creates a random verifier and state, keeps them in `sessionStorage` of the tab and opens
   the Keycloak page with only the SHA-256 of the verifier and the chosen language (`ui_locales`).
2. Keycloak checks the password against the directory and sends the person back with a code.
3. The client accepts the code only with the same state, removes it from the address and exchanges
   it, with the verifier, for the tokens.
4. Before the access token expires it is renewed with the refresh token. "Sign out" closes the
   Keycloak session too and comes back to the home screen.

The sign-in page has the MediTrack design (`deploy/keycloak/themes/meditrack`). The desktop and
mobile apps show the form of this client instead and send it to Keycloak with the password grant:
the desktop app through its main process (`clients/desktop/README.md`), the mobile app directly
with the client `meditrack-android` (`clients/mobile/README.md`).

## Security

- In the browser the password is typed only on the Keycloak page, never in this client.
- The tokens are kept in memory only: never in storage, the address or the logs. After a reload the
  open Keycloak session signs the person in again silently (`prompt=none`); `sessionStorage` keeps
  only a flag saying that a session was open, never a token.
- Every refused sign-in shows the same message.
- Only the chosen language is stored in `localStorage`.

## Tests

| Kind | Tool | Where |
| --- | --- | --- |
| Unit and functional (component) | Vitest + Testing Library | `src/**/*.test.ts(x)` |
| UI and usability (axe), desktop and phone sizes, services answered by the test | Playwright | `ui/` |
| End-to-end: whole business flows with the real system (Keycloak, four roles, MS-02, MS-03, Kafka, OpenSearch) | Playwright | `e2e/`, started by `tests/system/run.sh` |
| Load (whole system) | Apache JMeter 5.6.3, Docker image | `tests/load/` at the repository root |

They run in GitHub Actions (`.github/workflows/ci.yml`) on every pull request into `dev`, `qa` and
`main`, as the jobs `unit-tests`, `usability-tests` (the UI tests), `e2e-tests` and `load-tests`.
Each job uploads its report as an artifact. The load test is described in `tests/load/README.md`.

An end-to-end test is one whole business process across several services, from the first screen to
the last, with nothing faked: for example a referral sent by a physician, accepted by the receiving
coordinator, closed by the origin and seen by the patient. Checking one screen or only the sign-in is
not an end-to-end test.

The UI tests in `ui/` answer the service calls themselves, so they run without the services; they
check the screens, accessibility and the phone size. A stand-in for Keycloak (`ui/keycloak.ts`)
serves a sign-in page, sends the browser back with a code and answers the token call, so the whole
PKCE round trip is exercised. The end-to-end tests in `e2e/` fill the real Keycloak page.
To try the real flow, start the services with `bash automation/n8n/run-local.sh` from the repository
root and then `npm run dev:web` there (or `npm run dev` here).
