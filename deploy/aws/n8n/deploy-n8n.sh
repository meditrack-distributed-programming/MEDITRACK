#!/usr/bin/env bash
# Deploys n8n on its own host. GitHub Actions runs it through AWS Systems Manager. It reads (or
# creates, the first time) the shared secrets of the environment in Secrets Manager, loads the
# credentials and the workflows into n8n, and starts it. Nothing secret is written to a file that
# stays on the disk.
#
# Usage: deploy-n8n.sh <qa|prod> <ECR registry> <n8n image tag> <mail address for the alerts>
set -euo pipefail

readonly ENVIRONMENT="$1" REGISTRY="$2" N8N_TAG="$3" MAIL_FROM="${4:-}"
readonly NAME="meditrack-$ENVIRONMENT"
readonly SECRET_ID="$NAME/automation"
readonly DIR=/opt/meditrack-n8n
export REGISTRY N8N_TAG

say() { printf '\n== %s\n' "$1"; }
compose() { docker compose -f "$DIR/docker-compose.yml" "$@"; }
n8n_exec() { compose exec -T n8n "$@"; }
healthy() { curl -s -f -m 10 --retry 30 --retry-delay 4 --retry-all-errors -o /dev/null "$1"; }
private_ip_of() {
    aws ec2 describe-instances \
        --filters "Name=tag:Name,Values=$1" "Name=instance-state-name,Values=running" \
        --query 'Reservations[0].Instances[0].PrivateIpAddress' --output text
}

install -d -m 700 "$DIR"
imds_token="$(curl -sf -X PUT http://169.254.169.254/latest/api/token \
    -H 'X-aws-ec2-metadata-token-ttl-seconds: 300')"
AWS_REGION="$(curl -sf -H "X-aws-ec2-metadata-token: $imds_token" \
    http://169.254.169.254/latest/meta-data/placement/region)"
export AWS_REGION AWS_DEFAULT_REGION="$AWS_REGION"

say "1/5 Reading the shared secrets"
# Created once: MS-01 and n8n must hold the same two values
if ! aws secretsmanager describe-secret --secret-id "$SECRET_ID" >/dev/null 2>&1; then
    (umask 077 && python3 - "$DIR/automation-secret.json" <<'PY'
import json, secrets, sys
json.dump({"webhook_token": secrets.token_hex(32), "client_secret": secrets.token_hex(32)},
          open(sys.argv[1], "w"))
PY
    )
    aws secretsmanager create-secret --name "$SECRET_ID" \
        --description "Shared secrets of MS-01 and n8n" \
        --secret-string "file://$DIR/automation-secret.json" >/dev/null
    shred -u "$DIR/automation-secret.json" 2>/dev/null || rm -f "$DIR/automation-secret.json"
    echo "Secret $SECRET_ID created"
fi
secret="$(aws secretsmanager get-secret-value --secret-id "$SECRET_ID" --query SecretString --output text)"

app_ip="$(private_ip_of "$NAME-app")"
[[ -n "$app_ip" && "$app_ip" != "None" ]] || { echo "The application host $NAME-app is not running"; exit 1; }
export MEDITRACK_MS01_URL="http://$app_ip:8081" MEDITRACK_MS06_URL="http://$app_ip:8086"
export MEDITRACK_MAIL_FROM="$MAIL_FROM"

say "2/5 Pulling n8n $N8N_TAG"
aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
compose pull --quiet
# The page that answered before the first deployment
docker rm -f placeholder >/dev/null 2>&1 || true

say "3/5 Starting n8n"
compose up -d --wait n8n
healthy http://localhost:5678/healthz

say "4/5 Loading the credentials of MS-01"
# Sent through the standard input, so the values never appear in a process list
printf '%s' "$secret" |
    n8n_exec sh -c 'umask 077 && node -e "$0" && n8n import:credentials --input=/tmp/credentials.json
        status=$?; : > /tmp/credentials.json; exit $status' '
const fs = require("fs");
const s = JSON.parse(fs.readFileSync(0, "utf8"));
fs.writeFileSync("/tmp/credentials.json", JSON.stringify([
  { id: "meditrackHook001", name: "MediTrack webhook token", type: "httpHeaderAuth",
    data: { name: "X-MediTrack-Webhook-Token", value: s.webhook_token } },
  { id: "meditrackClient1", name: "MediTrack n8n client", type: "httpBasicAuth",
    data: { user: "n8n", password: s.client_secret } },
]));
' >/dev/null
unset secret

say "5/5 Loading the workflows"
gmail_id="$(n8n_exec node -e '
const fs = require("fs");
const base = "/usr/local/lib/node_modules/n8n/node_modules/.pnpm/";
const sqlite3 = require(base + fs.readdirSync(base).find(d => d.startsWith("sqlite3@")) + "/node_modules/sqlite3");
const db = new sqlite3.Database("/home/node/.n8n/database.sqlite", sqlite3.OPEN_READONLY);
db.get("select id from credentials_entity where type = ? and name = ?",
    ["gmailOAuth2", "MediTrack Gmail API"], (e, row) => process.stdout.write(row ? row.id : ""));
' | tr -d '\r')"
if [[ -z "$gmail_id" ]]; then
    cat <<MSG
n8n is running, but it has no Google credential named "MediTrack Gmail API" yet, so the
workflows were not loaded. Open the editor through a Session Manager tunnel, create the
credential, and run this deployment again (see deploy/aws/README.md).
MSG
    exit 0
fi
n8n_exec mkdir -p /tmp/meditrack-workflows
for file in "$DIR"/workflows/*.json; do
    # The files name the Google credential with a fixed id; this n8n gave it another one
    sed "s/meditrackGmail01/$gmail_id/g" "$file" |
        n8n_exec sh -c "cat > /tmp/meditrack-workflows/$(basename "$file")"
done
n8n_exec n8n import:workflow --separate --input=/tmp/meditrack-workflows
n8n_exec n8n publish:workflow --id=meditrackErrors1
n8n_exec n8n publish:workflow --id=meditrackPatient
compose restart n8n
healthy http://localhost:5678/healthz
compose ps --format 'table {{.Service}}\t{{.Status}}'
echo "n8n $N8N_TAG is running with the workflows published"
