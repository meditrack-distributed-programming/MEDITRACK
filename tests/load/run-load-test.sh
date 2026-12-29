#!/usr/bin/env bash
# Starts MS-01, MS-06, Keycloak, the web client (and MS-02 and MS-03 when they are here) with Docker Compose, runs the JMeter load test from its
# Docker image inside the same network and checks the thresholds. Used by the pipeline and by hand.
# The jars must be built first: ./gradlew :services:ms01-identity:bootJar :services:ms02-facilities:bootJar :services:ms03-referrals:bootJar :services:ms06-notifications:bootJar
set -euo pipefail
cd "$(dirname "$0")/../.."
# Git Bash on Windows would rewrite the paths given to the container
export MSYS_NO_PATHCONV=1

readonly JMETER_IMAGE="alpine/jmeter:5.6.3@sha256:9fe8c9e66350dc1760fa77054e81f37aec551949d87d6d003c9a7dea190e7b0b"
readonly RESULTS=tests/load/results
# MS-02 and MS-03 join the system when both are in the branch
referrals=(); [[ -e services/ms02-facilities/Dockerfile && -e services/ms03-referrals/Dockerfile ]] && referrals=(-f deploy/ci/compose.referrals.yml)
compose() { docker compose -f deploy/ci/compose.yml "${referrals[@]}" "$@"; }

# Random secrets for this run only; nothing is stored
CI_DB_PASSWORD="$(openssl rand -hex 16)"
CI_CLIENT_SECRET="$(openssl rand -hex 24)"
CI_KEYCLOAK_DB_PASSWORD="$(openssl rand -hex 16)"
export CI_DB_PASSWORD CI_CLIENT_SECRET CI_KEYCLOAK_DB_PASSWORD

cleanup() {
    status=$?
    if (( status != 0 )); then compose logs --tail 40 keycloak ms01 ms02 ms03 ms06 web || true; fi
    # Volumes are removed only on the disposable machine of the pipeline
    if [[ "${CI:-}" == true ]]; then compose down -v --remove-orphans >/dev/null 2>&1 || true
    else compose down --remove-orphans >/dev/null 2>&1 || true; fi
    exit "$status"
}
trap cleanup EXIT

echo "== Starting the system"
# Keycloak imports its realm on the first start, which takes a few minutes on a busy machine
compose up -d --build --wait --wait-timeout 420
compose ps --format 'table {{.Service}}\t{{.Status}}'

echo "== Warm-up (not measured): the first calls of a new JVM are slow"
compose exec -T web sh -c 'for i in $(seq 1 30); do
    wget -q -O /dev/null http://localhost/
    wget -q -O /dev/null http://keycloak:8080/realms/meditrack/protocol/openid-connect/certs
    wget -q -O /dev/null http://localhost/api/v1/notifications 2>/dev/null || true
done'

echo "== Load test"
rm -rf "$RESULTS" && mkdir -p "$RESULTS"
docker run --rm --network meditrack-ci_default -v "$(pwd -W 2>/dev/null || pwd)/tests/load:/load" \
    "$JMETER_IMAGE" -n -t /load/meditrack-load.jmx \
    -Jclient_secret="$CI_CLIENT_SECRET" ${LOAD_OPTIONS:-} \
    -l /load/results/results.csv -j /load/results/jmeter.log -e -o /load/results/report

echo "== Thresholds: at most 1 % errors, 95th percentile under 1.5 s"
# python3 on Linux; on Windows "python3" can be a shortcut to the Store, so the one that runs is used
for python in python3 python; do "$python" -c '' 2>/dev/null && break; done
"$python" tests/load/check-thresholds.py "$RESULTS/report" 1 1500
