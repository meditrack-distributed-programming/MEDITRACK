#!/usr/bin/env bash
# Runs the k6 stress test from its Docker image.
#
# Without variables it starts the system with Docker Compose and tests it (what the pipeline does);
# the jars must be built first: ./gradlew :services:ms01-identity:bootJar :services:ms02-facilities:bootJar :services:ms03-referrals:bootJar :services:ms06-notifications:bootJar
# With API_URL and WEB_URL it tests a deployed environment instead:
#   API_URL=https://... WEB_URL=http://... bash tests/stress/run-stress-test.sh
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1

readonly K6_IMAGE="grafana/k6:1.5.0"
readonly RESULTS=tests/stress/results
# MS-02 and MS-03 join the system when both are in the branch
referrals=(); [[ -e services/ms02-facilities/Dockerfile && -e services/ms03-referrals/Dockerfile ]] && referrals=(-f deploy/ci/compose.referrals.yml)
compose() { docker compose -f deploy/ci/compose.yml "${referrals[@]}" "$@"; }
network=()

if [[ -z "${API_URL:-}" ]]; then
    # Random secrets for this run only; nothing is stored
    CI_DB_PASSWORD="$(openssl rand -hex 16)"
    CI_CLIENT_SECRET="$(openssl rand -hex 24)"
    export CI_DB_PASSWORD CI_CLIENT_SECRET

    cleanup() {
        status=$?
        if (( status != 0 )); then compose logs --tail 40 ms01 ms02 ms03 ms06 web || true; fi
        # Volumes are removed only on the disposable machine of the pipeline
        if [[ "${CI:-}" == true ]]; then compose down -v --remove-orphans >/dev/null 2>&1 || true
        else compose down --remove-orphans >/dev/null 2>&1 || true; fi
        exit "$status"
    }
    trap cleanup EXIT

    echo "== Starting the system"
    compose up -d --build --wait --wait-timeout 300
    echo "== Warm-up (not measured): the first calls of a new JVM are slow"
    compose exec -T web sh -c 'for i in $(seq 1 30); do
        wget -q -O /dev/null http://localhost/.well-known/jwks.json
        wget -q -O /dev/null http://localhost/api/v1/notifications 2>/dev/null || true
    done'
    API_URL=http://web WEB_URL=http://web
    network=(--network meditrack-ci_default)
fi

echo "== Stress test"
mkdir -p "$RESULTS"
docker run --rm -i "${network[@]}" -e API_URL="$API_URL" -e WEB_URL="${WEB_URL:?set WEB_URL}" \
    "$K6_IMAGE" run --quiet - < tests/stress/stress.js | tee "$RESULTS/summary.txt"
