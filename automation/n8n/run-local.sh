#!/usr/bin/env bash
# Runs the patient email flow on this computer: loads the workflows into n8n with new secrets,
# starts the directory, the databases, MS-06 and MS-01, and stays running until Ctrl+C.
#
# Before the first run: n8n is up (see automation/n8n/README.md) and has the Google credential
# "MediTrack Gmail API". The secrets of this run are kept in memory and in n8n, never in a file.
# EXIT_WHEN_READY=1 stops as soon as everything is healthy, to check the setup.
set -euo pipefail
cd "$(dirname "$0")/../.."
# Git Bash on Windows would rewrite the paths inside the containers
export MSYS_NO_PATHCONV=1

readonly OUT=build/local-demo
readonly PG=meditrack-demo-pg
mkdir -p "$OUT"
ms01_pid=""
ms06_pid=""

compose() { docker compose -f deploy/compose/docker-compose.yml "$@"; }
n8n_exec() { compose exec -T n8n "$@"; }
say() { printf '\n== %s\n' "$1"; }
fail() { echo "ERROR: $1" >&2; exit 1; }
healthy() { curl -s -f -m 10 --retry 60 --retry-delay 2 --retry-all-errors -o /dev/null "$1"; }

cleanup() {
    say "Stopping MediTrack (n8n keeps running)"
    [[ -n "$ms01_pid" ]] && kill "$ms01_pid" 2>/dev/null || true
    [[ -n "$ms06_pid" ]] && kill "$ms06_pid" 2>/dev/null || true
    # Started with --rm, so stopping it also deletes its data
    docker stop "$PG" >/dev/null 2>&1 || true
    compose stop samba-ad dynamodb-local >/dev/null 2>&1 || true
}
trap cleanup EXIT

# Waits for n8n, which can still be starting after "docker start"
healthy http://localhost:5678/healthz || fail "n8n is not running: docker start meditrack-n8n-1"

say "1/4 Loading the workflows into n8n"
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
export N8N_WEBHOOK_TOKEN N8N_CLIENT_SECRET
# Sent through the standard input, so the values never appear in a process list
printf '%s\n' "$N8N_WEBHOOK_TOKEN" "$N8N_CLIENT_SECRET" |
    n8n_exec sh -c 'umask 077 && node -e "$0" && n8n import:credentials --input=/tmp/credentials.json
        status=$?; : > /tmp/credentials.json; exit $status' '
const fs = require("fs");
const [token, secret] = fs.readFileSync(0, "utf8").split("\n");
fs.writeFileSync("/tmp/credentials.json", JSON.stringify([
  { id: "meditrackHook001", name: "MediTrack webhook token", type: "httpHeaderAuth",
    data: { name: "X-MediTrack-Webhook-Token", value: token } },
  { id: "meditrackClient1", name: "MediTrack n8n client", type: "httpBasicAuth",
    data: { user: "n8n", password: secret } },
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
    compose restart n8n
} >>"$OUT/n8n-setup.log" 2>&1 || fail "could not load the workflows, see $OUT/n8n-setup.log"
healthy http://localhost:5678/healthz || fail "n8n did not come back"
echo "Workflows published"

say "2/4 Starting the directory and the databases"
compose up -d --wait samba-ad dynamodb-local >"$OUT/compose.log" 2>&1 || fail "see $OUT/compose.log"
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

jar_of() { ls "services/$1/build/libs/"*.jar 2>/dev/null | grep -v plain | head -1; }
if [[ -z "$(jar_of ms01-identity)" || -z "$(jar_of ms06-notifications)" ]]; then
    ./gradlew :services:ms01-identity:bootJar :services:ms06-notifications:bootJar --console=plain -q
fi

say "3/4 Starting MS-06 (notifications)"
DYNAMODB_ENDPOINT=http://localhost:8000 NOTICES_CREATE_TABLE=true \
    java -Xmx256m -jar "$(jar_of ms06-notifications)" >"$OUT/ms06.log" 2>&1 &
ms06_pid=$!
healthy http://localhost:8086/actuator/health || fail "MS-06 did not start, see $OUT/ms06.log"
echo "MS-06 healthy"

say "4/4 Starting MS-01 (identity)"
# n8n answers after its last step. MS-01 must wait longer than the slowest run: if it gives up
# earlier it sends the event again while the first run goes on, and the email is sent twice
DB_URL=jdbc:postgresql://localhost:5499/ms01 DB_PASSWORD="$db_password" \
    FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed JWT_EPHEMERAL_KEY=true \
    LDAP_CA_CERTIFICATE="$(pwd -W 2>/dev/null || pwd)/$OUT/ca.crt" \
    LDAP_REGISTRAR_PASSWORD="$registrar_password" \
    N8N_WEBHOOK_URL=http://localhost:5678/webhook/meditrack MEDITRACK_OUTBOX_WEBHOOK_READ_TIMEOUT=90s \
    java -Xmx256m -jar "$(jar_of ms01-identity)" >"$OUT/ms01.log" 2>&1 &
ms01_pid=$!
healthy http://localhost:8081/actuator/health || fail "MS-01 did not start, see $OUT/ms01.log"
echo "MS-01 healthy"

say "MediTrack is ready"
cat <<'EOF'
Leave this window open. In a SECOND terminal register a patient with a new user name, a
password of your choice and an address you own:

curl -s http://localhost:8081/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"<new user name>","password":"<patient password>","email":"you+patient1@gmail.com"}'

Then open the email on this computer and press the link. Press Ctrl+C here to stop.
EOF
[[ "${EXIT_WHEN_READY:-}" == 1 ]] && exit 0

say "Events (live)"
tail -n 0 -F "$OUT/ms01.log" "$OUT/ms06.log" 2>/dev/null |
    grep --line-buffered '"event":' |
    sed -u -E 's/.*"@timestamp":"[^T]*T([0-9:]{8}).*"message":"([^"]*)".*/\1  \2/'
