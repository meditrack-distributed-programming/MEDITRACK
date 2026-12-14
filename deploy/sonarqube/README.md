# SonarQube (static analysis, SAST)

SonarQube Community Build reads the source code without running it and reports bugs, vulnerabilities,
security hotspots, code smells, duplication and test coverage, with the A to E ratings and a Quality
Gate (pass or fail). MediTrack has two SonarQube projects:

| Project key | What it analyzes | Configuration |
|---|---|---|
| `meditrack-services` | MS-01, MS-02, MS-03 and MS-06 (Java, coverage from JaCoCo) | `sonar` block of the root `build.gradle` |
| `meditrack-web` | The web client that the desktop and Android clients also load (TypeScript, coverage from Vitest) | `clients/web/sonar-project.properties` |

The same compose file serves two uses: a server on your machine, to read the report in the browser, and
the `sonarqube` job of the pipeline, when no shared server is configured.

## Start the server on your machine

It needs about 2.5 GB of memory, so stop the other containers of the project first. In Git Bash, from
the root of the repository:

```bash
export SONAR_DB_PASSWORD=any-local-value   # protects only this local database; it is not the login
docker compose -f deploy/sonarqube/compose.yml up -d --wait
```

`--wait` returns when the health check passes (the first start takes one or two minutes). Open
<http://localhost:9000>. The first login is `admin` / `admin`; SonarQube asks for a new password.

The server only listens on `127.0.0.1`. Elasticsearch runs without mmap (`node.store.allow_mmap=false`),
so you do not have to change `vm.max_map_count` in WSL.

## Create the analysis token

In the web interface: your avatar, My Account, Security, Generate Tokens, type **Global Analysis
Token**. Copy it once. Keep it in your shell, never in a file of the repository:

```bash
export SONAR_HOST_URL=http://localhost:9000
export SONAR_TOKEN=<the token>
```

## Analyze

Services (the tests run first because the coverage comes from them; the functional tests need Docker):

```bash
./gradlew jacocoTestReport sonar
```

Web client:

```bash
npm run test:coverage --workspace=meditrack-web
cd clients/web && npx @sonar/scan
```

Open <http://localhost:9000/projects>. Add `-Dsonar.qualitygate.wait=true` to either command to make it
fail when the Quality Gate fails, as the pipeline does.

## Stop and start again

```bash
docker compose -f deploy/sonarqube/compose.yml stop     # keeps the analysis history
docker compose -f deploy/sonarqube/compose.yml start
```

`down` also keeps the history, because it lives in named volumes (`meditrack-sonarqube_*`). Only
`down -v` deletes it.

## In the pipeline

The `sonarqube` job of `.github/workflows/ci.yml`:

1. runs the tests of the services with JaCoCo and the Vitest tests with coverage;
2. uses the shared server when the secrets `SONAR_HOST_URL` and `SONAR_TOKEN` exist; if they do not, it
   starts this compose file inside the job (`.github/scripts/sonarqube-server.sh`), with a random
   database password and a masked token;
3. analyzes both projects and waits for the Quality Gate, so the job fails with it;
4. saves the measures, issues and hotspots as JSON (`.github/scripts/sonarqube-report.sh`), shows the
   ratings in the summary of the run and uploads everything as the artifact `sonarqube-report`.

The `deploy` job needs `sonarqube`, so a failed gate stops the deployment.

A server that lives only during the job has no history between runs. For the evolution of the quality
across versions, point the secrets at a server that stays up.
