#!/usr/bin/env bash
# Starts the whole system (web client, MS-01, MS-06, MS-11, MS-02, MS-03, MS-09 and MS-05 when they are in the
# branch, their databases, Kafka, OpenSearch, RabbitMQ, n8n, the directory and Keycloak) with
# Docker Compose and runs the end-to-end tests against it.
#
# Usage: run.sh
# The jars must be built first: ./gradlew :services:ms01-identity:bootJar :services:ms02-facilities:bootJar :services:ms03-referrals:bootJar :services:ms05-tracking:bootJar :services:ms06-notifications:bootJar :services:ms09-audit:bootJar :services:ms11-patients:bootJar
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1

# MS-02 and MS-03 join the system when both are in the branch
referrals=(); [[ -e services/ms02-facilities/Dockerfile && -e services/ms03-referrals/Dockerfile ]] && referrals=(-f deploy/ci/compose.referrals.yml)
# MS-09 reads the events of MS-03, so it joins only together with them
audit=(); [[ ${#referrals[@]} -gt 0 && -e services/ms09-audit/Dockerfile ]] && audit=(-f deploy/ci/compose.audit.yml)
# MS-05 and the notice of the physician (RabbitMQ and n8n) follow the referral events, and the test
# of that flow also reads the audit trail, so they join only together with MS-09
notices=(); [[ ${#audit[@]} -gt 0 && -e services/ms05-tracking/Dockerfile ]] && notices=(-f deploy/ci/compose.notices.yml)
compose() { docker compose -f deploy/ci/compose.yml "${referrals[@]}" "${audit[@]}" "${notices[@]}" -f deploy/ci/compose.directory.yml "$@"; }

work="$(mktemp -d)"
# Random secrets for this run only
CI_DB_PASSWORD="$(openssl rand -hex 16)"
CI_CLIENT_SECRET="$(openssl rand -hex 24)"
CI_KEYCLOAK_DB_PASSWORD="$(openssl rand -hex 16)"
# Shared by MS-01 and MS-11 only: the token of the internal route of the registration saga
CI_MS11_TOKEN="$(openssl rand -hex 32)"
CI_RABBITMQ_PASSWORD="$(openssl rand -hex 16)"
# The own RabbitMQ user of MS-05, which only publishes the live alerts (MQTT)
CI_MQTT_PASSWORD="$(openssl rand -hex 16)"
CI_CA_FILE="$(cd "$work" && (pwd -W 2>/dev/null || pwd))/ca.crt"
export CI_DB_PASSWORD CI_CLIENT_SECRET CI_KEYCLOAK_DB_PASSWORD CI_MS11_TOKEN CI_RABBITMQ_PASSWORD CI_MQTT_PASSWORD CI_CA_FILE

cleanup() {
    status=$?
    logged=(samba-ad keycloak ms01 ms02 ms03 ms06 ms11 web); (( ${#audit[@]} )) && logged+=(ms09)
    (( ${#notices[@]} )) && logged+=(ms05 n8n rabbitmq)
    if (( status != 0 )); then compose logs --tail 60 "${logged[@]}" || true; fi
    # Volumes are removed only on the disposable machine of the pipeline
    if [[ "${CI:-}" == true ]]; then compose down -v --remove-orphans >/dev/null 2>&1 || true
    else compose down --remove-orphans >/dev/null 2>&1 || true; fi
    rm -rf "$work"
    exit "$status"
}
trap cleanup EXIT

echo "== Starting the directory"
compose up -d --build --wait --wait-timeout 600 samba-ad
compose cp samba-ad:/var/lib/samba/private/tls/ca.crt "$CI_CA_FILE"
chmod 644 "$CI_CA_FILE"
secret_of() { compose exec -T samba-ad cat "/var/lib/samba/meditrack-secrets/$1" | tr -d '\r'; }
CI_REGISTRAR_PASSWORD="$(secret_of registrar-password)"
CI_KEYCLOAK_READER_PASSWORD="$(secret_of keycloak-reader-password)"
export CI_REGISTRAR_PASSWORD CI_KEYCLOAK_READER_PASSWORD
# The passwords of the synthetic users, random in each run, for the tests of every role
users="$(secret_of synthetic-users.csv)"
password_of() { awk -F, -v user="$1" '$1 == user { print $2 }' <<<"$users"; }
patient_password="$(password_of patient01)"

echo "== Starting the services"
# Keycloak imports its realm on the first start, which takes a few minutes on a busy machine
compose up -d --build --wait --wait-timeout 420
compose ps --format 'table {{.Service}}\t{{.Status}}'

if (( ${#notices[@]} )); then
    echo "== Loading the referral workflows into n8n"
    # The credentials of this run: the client secret that Keycloak got, and the brokers of the
    # network. Sent through the standard input, so the values never appear in a process list
    printf '%s\n' "$CI_CLIENT_SECRET" "$CI_RABBITMQ_PASSWORD" |
        compose exec -T n8n sh -c 'umask 077 && node -e "$0" && n8n import:credentials --input=/tmp/credentials.json
            status=$?; : > /tmp/credentials.json; exit $status' '
const fs = require("fs");
const [secret, brokerPassword] = fs.readFileSync(0, "utf8").split("\n");
fs.writeFileSync("/tmp/credentials.json", JSON.stringify([
  { id: "meditrackClient1", name: "MediTrack n8n client", type: "httpBasicAuth",
    data: { user: "meditrack-n8n", password: secret } },
  { id: "meditrackKafka01", name: "MediTrack Kafka", type: "kafka",
    data: { clientId: "meditrack-n8n", brokers: "kafka:19092", ssl: false, authentication: false } },
  { id: "meditrackRabbit1", name: "MediTrack RabbitMQ", type: "rabbitmq",
    data: { hostname: "rabbitmq", port: 5672, username: "meditrack", password: brokerPassword,
            vhost: "meditrack", ssl: false } },
]));
'
    # Only the two workflows of the referral notices: the emails of the patients need a Google account
    compose exec -T n8n mkdir -p /tmp/meditrack-workflows
    for workflow in referral-events referral-delivery; do
        compose exec -T n8n sh -c "cat > /tmp/meditrack-workflows/$workflow.json" < "automation/n8n/workflows/$workflow.json"
    done
    compose exec -T n8n n8n import:workflow --separate --input=/tmp/meditrack-workflows
    compose exec -T n8n n8n publish:workflow --id=meditrackRefEvts
    compose exec -T n8n n8n publish:workflow --id=meditrackRefDlvr
    # A published workflow starts listening after a restart
    compose restart n8n
    for _ in $(seq 1 60); do
        compose exec -T n8n wget -q -O /dev/null http://127.0.0.1:5678/healthz 2>/dev/null && break
        sleep 3
    done
    compose exec -T n8n wget -q -O /dev/null http://127.0.0.1:5678/healthz
    echo "n8n listens to the referral events and the deadline alerts"
fi

echo "== Checking the realm of Keycloak"
# The subject of a person in the tokens of Keycloak is its objectGUID in the directory
guid_of() {
    compose exec -T samba-ad ldbsearch -H /var/lib/samba/private/sam.ldb "(sAMAccountName=$1)" objectGUID |
        tr -d '\r' | awk '$1 == "objectGUID:" { print $2 }'
}
physician_guid="$(guid_of physician01)"
# With MS-02 and MS-03 in the branch, the token of Keycloak is also sent to the three services
api_url=""; (( ${#referrals[@]} )) && api_url=http://localhost:18080
KEYCLOAK_URL=http://localhost:18180 VERIFY_WEB_URL=http://localhost:18080 VERIFY_N8N_SECRET="$CI_CLIENT_SECRET" VERIFY_PHYSICIAN_GUID="$physician_guid" \
    VERIFY_API_URL="$api_url" VERIFY_PHYSICIAN_PASSWORD="$(password_of physician01)" bash deploy/keycloak/verify-realm.sh

E2E_PATIENT_PASSWORD="$patient_password" E2E_PATIENT_ID="$(guid_of patient01)" E2E_CLIENT_SECRET="$CI_CLIENT_SECRET" \
    E2E_PHYSICIAN_PASSWORD="$(password_of physician01)" E2E_ORIGIN_COORDINATOR_PASSWORD="$(password_of origcoord01)" \
    E2E_RECEIVING_COORDINATOR_PASSWORD="$(password_of recvcoord01)" E2E_ADMIN_PASSWORD="$(password_of mtadmin01)" \
    E2E_AUDITOR_PASSWORD="$(password_of auditor01)" E2E_REFERRALS="${#referrals[@]}" E2E_AUDIT="${#audit[@]}" \
    E2E_NOTICES="${#notices[@]}" \
    npm exec --workspace=meditrack-web -- playwright test --config playwright.system.config.ts
