#!/usr/bin/env bash
# Runs the patient emails and the referral notices on this computer: loads the workflows into n8n
# with new secrets, starts the directory, Keycloak, the databases, MS-06, MS-01, MS-02 and MS-03,
# and stays running until Ctrl+C. n8n gets its service token from Keycloak (US-58).
#
# Before the first run: n8n is up (see automation/n8n/README.md) and has the Google credential
# "MediTrack Gmail API", and RABBITMQ_PASSWORD holds the password RabbitMQ was started with.
# The registration also creates the profile of the patient in MS-11 (US-63): its container runs
# and MS11_INTERNAL_TOKEN holds the token it was started with.
# The secrets of this run are kept in memory and in n8n; only Keycloak writes its own to
# build/keycloak, readable only by you (see deploy/keycloak/start-local.sh).
# EXIT_WHEN_READY=1 stops as soon as everything is healthy, to check the setup.
set -euo pipefail
cd "$(dirname "$0")/../.."
# Git Bash on Windows would rewrite the paths inside the containers
export MSYS_NO_PATHCONV=1

readonly OUT=build/local-demo
readonly PG=meditrack-demo-pg
readonly PG_MS02=meditrack-demo-pg-ms02
readonly PG_MS03=meditrack-demo-pg-ms03
mkdir -p "$OUT"
ms01_pid=""
ms06_pid=""
ms02_pid=""
ms03_pid=""

compose() { docker compose -f deploy/compose/compose.yml "$@"; }
n8n_exec() { compose exec -T n8n "$@"; }
say() { printf '\n== %s\n' "$1"; }
fail() { echo "ERROR: $1" >&2; exit 1; }
healthy() { curl -s -f -m 10 --retry 60 --retry-delay 2 --retry-all-errors -o /dev/null "$1"; }

cleanup() {
    say "Stopping MediTrack (n8n keeps running)"
    [[ -n "$ms01_pid" ]] && kill "$ms01_pid" 2>/dev/null || true
    [[ -n "$ms06_pid" ]] && kill "$ms06_pid" 2>/dev/null || true
    [[ -n "$ms02_pid" ]] && kill "$ms02_pid" 2>/dev/null || true
    [[ -n "$ms03_pid" ]] && kill "$ms03_pid" 2>/dev/null || true
    # Started with --rm, so stopping it also deletes its data
    docker stop "$PG" "$PG_MS02" "$PG_MS03" >/dev/null 2>&1 || true
    compose --profile keycloak stop keycloak postgres-keycloak >/dev/null 2>&1 || true
    compose stop samba-ad dynamodb-local >/dev/null 2>&1 || true   # the brokers stay with n8n
}
trap cleanup EXIT

# Waits for n8n, which can still be starting after "docker start"
healthy http://localhost:5678/healthz || fail "n8n is not running: docker start meditrack-n8n-1"
[[ -n "${RABBITMQ_PASSWORD:-}" ]] || fail "export RABBITMQ_PASSWORD, the password RabbitMQ was started with"
[[ -n "${MS11_INTERNAL_TOKEN:-}" ]] || fail "export MS11_INTERNAL_TOKEN, the token MS-11 was started with:
  export MS11_INTERNAL_TOKEN=\"\$(openssl rand -hex 32)\"
  docker compose -f deploy/compose/compose.yml up -d ms11"
# A container created before US-58 does not have this setting; only a new container gets it
[[ -n "$(n8n_exec printenv MEDITRACK_KEYCLOAK_URL | tr -d '\r')" ]] ||
    fail "n8n does not know Keycloak yet. Create its container again (its data stays):
  export MEDITRACK_MAIL_FROM='<your address>'
  docker compose -f deploy/compose/compose.yml up -d n8n"

say "1/6 Loading the workflows into n8n"
gmail_id="$(n8n_exec node -e '
const fs = require("fs");
const base = "/usr/local/lib/node_modules/n8n/node_modules/.pnpm/";
const sqlite3 = require(base + fs.readdirSync(base).find(d => d.startsWith("sqlite3@")) + "/node_modules/sqlite3");
const db = new sqlite3.Database("/home/node/.n8n/database.sqlite", sqlite3.OPEN_READONLY);
db.get("select id from credentials_entity where type = ? and name = ?",
    ["gmailOAuth2", "MediTrack Gmail API"], (e, row) => process.stdout.write(row ? row.id : ""));
' | tr -d '\r')"
[[ -n "$gmail_id" ]] || fail 'n8n has no Google credential named "MediTrack Gmail API"'

N8N_WEBHOOK_TOKEN="$(openssl rand -hex 32)"
N8N_CLIENT_SECRET="$(openssl rand -hex 32)"
export N8N_WEBHOOK_TOKEN
# Sent through the standard input, so the values never appear in a process list. Kafka and
# RabbitMQ are reached by their names inside the network of Compose
printf '%s\n' "$N8N_WEBHOOK_TOKEN" "$N8N_CLIENT_SECRET" "${RABBITMQ_USER:-meditrack}" "$RABBITMQ_PASSWORD" |
    n8n_exec sh -c 'umask 077 && node -e "$0" && n8n import:credentials --input=/tmp/credentials.json
        status=$?; : > /tmp/credentials.json; exit $status' '
const fs = require("fs");
const [token, secret, brokerUser, brokerPassword] = fs.readFileSync(0, "utf8").split("\n");
fs.writeFileSync("/tmp/credentials.json", JSON.stringify([
  { id: "meditrackHook001", name: "MediTrack webhook token", type: "httpHeaderAuth",
    data: { name: "X-MediTrack-Webhook-Token", value: token } },
  { id: "meditrackClient1", name: "MediTrack n8n client", type: "httpBasicAuth",
    data: { user: "meditrack-n8n", password: secret } },
  { id: "meditrackKafka01", name: "MediTrack Kafka", type: "kafka",
    data: { clientId: "meditrack-n8n", brokers: "kafka:19092", ssl: false, authentication: false } },
  { id: "meditrackRabbit1", name: "MediTrack RabbitMQ", type: "rabbitmq",
    data: { hostname: "rabbitmq", port: 5672, username: brokerUser, password: brokerPassword,
            vhost: "meditrack", ssl: false } },
]));
' >"$OUT/n8n-setup.log" 2>&1 || fail "could not create the credentials, see $OUT/n8n-setup.log"

n8n_exec mkdir -p /tmp/meditrack-workflows
for file in automation/n8n/workflows/*.json; do
    # The files name the Google credential with a fixed id; this n8n gave it another one
    sed "s/meditrackGmail01/$gmail_id/g" "$file" |
        n8n_exec sh -c "cat > /tmp/meditrack-workflows/$(basename "$file")"
done
{
    n8n_exec n8n import:workflow --separate --input=/tmp/meditrack-workflows
    n8n_exec n8n publish:workflow --id=meditrackErrors1
    n8n_exec n8n publish:workflow --id=meditrackPatient
    n8n_exec n8n publish:workflow --id=meditrackRefEvts
    n8n_exec n8n publish:workflow --id=meditrackRefDlvr
    compose restart n8n
} >>"$OUT/n8n-setup.log" 2>&1 || fail "could not load the workflows, see $OUT/n8n-setup.log"
healthy http://localhost:5678/healthz || fail "n8n did not come back"
echo "Workflows published"

say "2/6 Starting the directory, the databases and the brokers"
# Kafka and RabbitMQ carry the referral events and the delivery jobs (US-44)
compose up -d --wait samba-ad dynamodb-local kafka rabbitmq >"$OUT/compose.log" 2>&1 || fail "see $OUT/compose.log"
compose cp samba-ad:/var/lib/samba/private/tls/ca.crt "$OUT/ca.crt" >>"$OUT/compose.log" 2>&1
registrar_password="$(compose exec -T samba-ad cat /var/lib/samba/meditrack-secrets/registrar-password | tr -d '\r\n')"
# The first answer of DynamoDB Local is slow; asked here so that MS-06 does not time out
curl -s -m 90 -o /dev/null -X POST http://localhost:8000 \
    -H 'X-Amz-Target: DynamoDB_20120810.ListTables' -H 'Content-Type: application/x-amz-json-1.0' \
    -H 'Authorization: AWS4-HMAC-SHA256 Credential=local/20260101/us-east-1/dynamodb/aws4_request, SignedHeaders=host, Signature=0' \
    -d '{}'
docker stop "$PG" >/dev/null 2>&1 || true
db_password="$(openssl rand -hex 16)"
POSTGRES_PASSWORD="$db_password" docker run -d --rm --name "$PG" -e POSTGRES_DB=ms01 -e POSTGRES_USER=ms01 \
    -e POSTGRES_PASSWORD -p 127.0.0.1:5499:5432 postgres:17-alpine >/dev/null
timeout 120 bash -c "until docker exec $PG pg_isready -h 127.0.0.1 -U ms01 -q; do sleep 2; done" ||
    fail "PostgreSQL did not start"
echo "Ready"

say "3/6 Starting Keycloak (sign-in and service tokens)"
# The same client secret that n8n got in step 1
KEYCLOAK_N8N_CLIENT_SECRET="$N8N_CLIENT_SECRET" bash deploy/keycloak/start-local.sh >"$OUT/keycloak.log" 2>&1 ||
    fail "Keycloak did not start, see $OUT/keycloak.log"
# MS-02, MS-03 and MS-06 accept only the tokens of Keycloak (US-57)
export KEYCLOAK_ISSUER=http://localhost:8180/realms/meditrack
export KEYCLOAK_JWKS_URI="$KEYCLOAK_ISSUER/protocol/openid-connect/certs"
echo "Keycloak ready"

jar_of() { ls "services/$1/build/libs/"*.jar 2>/dev/null | grep -v plain | head -1; }
if [[ -z "$(jar_of ms01-identity)" || -z "$(jar_of ms06-notifications)" ]]; then
    ./gradlew :services:ms01-identity:bootJar :services:ms06-notifications:bootJar --console=plain -q
fi

say "4/6 Starting MS-06 (notifications)"
DYNAMODB_ENDPOINT=http://localhost:8000 NOTICES_CREATE_TABLE=true \
    java -Xmx256m -jar "$(jar_of ms06-notifications)" >"$OUT/ms06.log" 2>&1 &
ms06_pid=$!
healthy http://localhost:8086/actuator/health || fail "MS-06 did not start, see $OUT/ms06.log"
echo "MS-06 healthy"

say "5/6 Starting MS-01 (identity)"
# Step 2 of the registration saga: MS-01 creates the profile of the new patient in MS-11. This
# computer runs the whole system, so the directory and MS-11 may answer slowly: MS-01 waits up to
# 20 s for each, as in the end-to-end tests of the pipeline
ms11_url="http://localhost:${MS11_PORT:-8091}"
healthy "$ms11_url/actuator/health" || fail "MS-11 is not running: docker compose -f deploy/compose/compose.yml up -d ms11"
# n8n answers after its last step. MS-01 must wait longer than the slowest run: if it gives up
# earlier it sends the event again while the first run goes on, and the email is sent twice
DB_URL=jdbc:postgresql://localhost:5499/ms01 DB_PASSWORD="$db_password" \
    LDAP_CA_CERTIFICATE="$(pwd -W 2>/dev/null || pwd)/$OUT/ca.crt" \
    LDAP_REGISTRAR_PASSWORD="$registrar_password" \
    N8N_WEBHOOK_URL=http://localhost:5678/webhook/meditrack MEDITRACK_OUTBOX_WEBHOOK_READ_TIMEOUT=90s \
    MS11_URL="$ms11_url" MS11_INTERNAL_TOKEN="$MS11_INTERNAL_TOKEN" \
    MEDITRACK_PATIENTREGISTRY_READTIMEOUT=20s \
    MEDITRACK_DIRECTORY_CONNECTTIMEOUT=20s MEDITRACK_DIRECTORY_READTIMEOUT=20s \
    java -Xmx256m -jar "$(jar_of ms01-identity)" >"$OUT/ms01.log" 2>&1 &
ms01_pid=$!
healthy http://localhost:8081/actuator/health || fail "MS-01 did not start, see $OUT/ms01.log"
echo "MS-01 healthy"

say "6/6 Starting MS-02 (facilities) and MS-03 (referrals)"
# Same way as MS-01: a jar on this computer and a PostgreSQL that is deleted when it stops, one
# database and one user per service. The passwords of this run are kept in memory only
start_db() {    # container, database and user (same name), port, password
    docker stop "$1" >/dev/null 2>&1 || true
    POSTGRES_PASSWORD="$4" docker run -d --rm --name "$1" -e POSTGRES_DB="$2" -e POSTGRES_USER="$2" \
        -e POSTGRES_PASSWORD -p "127.0.0.1:$3:5432" postgres:17-alpine >/dev/null
    timeout 120 bash -c "until docker exec $1 pg_isready -h 127.0.0.1 -U $2 -q; do sleep 2; done" ||
        fail "PostgreSQL of $2 did not start"
}
if [[ -z "$(jar_of ms02-facilities)" || -z "$(jar_of ms03-referrals)" ]]; then
    ./gradlew :services:ms02-facilities:bootJar :services:ms03-referrals:bootJar --console=plain -q
fi
ms02_password="$(openssl rand -hex 16)"
ms03_password="$(openssl rand -hex 16)"
start_db "$PG_MS02" ms02 5498 "$ms02_password"
start_db "$PG_MS03" ms03 5497 "$ms03_password"

# The facilities of the demo are loaded by the seed migration
DB_URL=jdbc:postgresql://localhost:5498/ms02 DB_USERNAME=ms02 DB_PASSWORD="$ms02_password" \
    FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed \
    java -Xmx256m -jar "$(jar_of ms02-facilities)" >"$OUT/ms02.log" 2>&1 &
ms02_pid=$!
healthy http://localhost:8082/actuator/health || fail "MS-02 did not start, see $OUT/ms02.log"
echo "MS-02 healthy"

# Both services download the public keys of Keycloak, the only issuer of the tokens. MS-03
# publishes its events to Kafka, where the workflow referral-events of n8n reads them
DB_URL=jdbc:postgresql://localhost:5497/ms03 DB_USERNAME=ms03 DB_PASSWORD="$ms03_password" \
    MS02_BASE_URL=http://localhost:8082 KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
    java -Xmx256m -jar "$(jar_of ms03-referrals)" >"$OUT/ms03.log" 2>&1 &
ms03_pid=$!
healthy http://localhost:8083/actuator/health || fail "MS-03 did not start, see $OUT/ms03.log"
echo "MS-03 healthy"

say "MediTrack is ready"
cat <<'EOF'
Leave this window open. In a SECOND terminal register a patient with a new user name, a
password of your choice, an address you own and a new identity card of 10 digits:

curl -s http://localhost:8081/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"<new user name>","password":"<patient password>","email":"you+patient1@gmail.com",
       "given_name":"Ana","family_name":"Torres","national_id":"<10 digits>","birth_date":"1990-03-14",
       "sex":"FEMALE","home_facility_id":"center-a"}'

Then open the email on this computer and press the link. Press Ctrl+C here to stop.
EOF
[[ "${EXIT_WHEN_READY:-}" == 1 ]] && exit 0

say "Events (live)"
tail -n 0 -F "$OUT/ms01.log" "$OUT/ms06.log" 2>/dev/null |
    grep --line-buffered '"event":' |
    sed -u -E 's/.*"@timestamp":"[^T]*T([0-9:]{8}).*"message":"([^"]*)".*/\1  \2/'
