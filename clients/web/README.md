# Web client

React 19 + TypeScript + Vite. Home, sign-in, patient registration and notification inbox, in English
and Spanish. It calls MS-01 (`/api/v1/auth/login`, `/api/v1/auth/register`) and MS-06
(`/api/v1/notifications`). The same build is wrapped by the mobile and desktop clients.

## Commands

Run them in `clients/web` (Node.js 22 or later).

| Command | What it does |
| --- | --- |
| `npm ci` | Installs the exact dependencies of `package-lock.json` |
| `npm run dev` | Serves the app at <http://localhost:5173> |
| `npm run build` | Type-checks and writes the static site to `dist/` |
| `npm test` | Unit and component tests (Vitest, Testing Library) |
| `npx playwright install chromium` | Downloads the test browser, once |
| `npm run test:e2e` | End-to-end tests (Playwright), desktop and phone sizes |
| `npm run lint` | Static checks (Oxlint) |

## Service addresses

Fixed at build time; no secrets are involved. Without settings the local ports are used.

| Variable | Default | Use |
| --- | --- | --- |
| `VITE_API_BASE_URL` | not set | One gateway for both services (QA, production) |
| `VITE_IDENTITY_URL` | `http://localhost:8081` | MS-01 |
| `VITE_NOTIFICATIONS_URL` | `http://localhost:8086` | MS-06 |

The services must allow the origin of the page (`MEDITRACK_CORS_ALLOWED_ORIGINS`); by default they
allow `http://localhost:5173`, `http://localhost:4173` and the desktop client.

## Security

- The access token is kept in memory only: never in storage, the address or the logs. Reloading the
  page signs the person out, and the session ends when the token expires (15 minutes).
- Every refused sign-in shows the same message, as the API does.
- Only the chosen language is stored in `localStorage`.

## Tests

| Kind | Tool | Where |
| --- | --- | --- |
| Unit and functional (component) | Vitest + Testing Library | `src/**/*.test.ts(x)` |
| End-to-end, desktop and phone sizes | Playwright | `e2e/` |
| Load | Apache JMeter 5.6.3 | `load/web-load.jmx` |

All three run in GitHub Actions (`.github/workflows/ci.yml`) on every pull request into `dev`, `qa`
and `main`, as the jobs `web-unit-tests`, `web-e2e-tests` and `web-load-tests`. Each job uploads its
report as an artifact.

The load test sends 20 users with 10 visits each to the built site (`npm run preview`). It fails
when any request fails or when the 95th percentile is above 1 second:

```bash
jmeter -n -t load/web-load.jmx -Jhost=localhost -Jport=4173 -l load-results/results.csv -e -o load-results/report
python load/check-thresholds.py load-results/report 0 1000
```

Change the load with `-Jthreads=50 -Jloops=20 -Jrampup=10`.

The end-to-end tests answer the service calls themselves, so they run in CI without MS-01 or MS-06.
To try the real flow, start the services with `bash automation/n8n/run-local.sh` from the repository
root and then `npm run dev`.
