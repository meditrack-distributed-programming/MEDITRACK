# Load test

Apache JMeter load test of the running system: the web client behind Nginx, MS-01 with PostgreSQL,
MS-06 with DynamoDB Local and Keycloak with the realm `meditrack`, all in Docker
(`deploy/ci/compose.yml`). JMeter runs from
its Docker image (`alpine/jmeter:5.6.3`, pinned by digest), so nothing is installed.

```bash
./gradlew :services:ms01-identity:bootJar :services:ms06-notifications:bootJar
bash tests/load/run-load-test.sh
```

The script creates random secrets for the run, starts the system, warms it up, runs
`meditrack-load.jmx`, checks the thresholds with `check-thresholds.py` and removes everything. The
HTML report is written to `tests/load/results/report`.

| Users | Requests | Checks |
| --- | --- | --- |
| 20 web visitors × 10 visits | Home page and its files; inbox without a session through the proxy | Page title, under 2 s; inbox answers 401 |
| 10 automation clients × 20 calls | Service token of `meditrack-n8n` from Keycloak (once per client); MS-06 creates a notice; public keys of the realm | 200, 201 with a new idempotency key, 200 |

The run fails when more than 1 % of the requests fail or the 95th percentile is above 1.5 s.
Change the load with `LOAD_OPTIONS="-Jthreads=50 -Jservice_threads=20"`.

Active Directory is not started: the sign-in of people needs it, so the test uses the service token
that Keycloak gives the automation client (`client_credentials`), which needs no directory.
