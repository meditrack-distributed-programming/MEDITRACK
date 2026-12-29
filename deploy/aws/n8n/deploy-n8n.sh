#!/usr/bin/env bash
# Deploys n8n on its own host. GitHub Actions runs it through AWS Systems Manager. It reads the
# shared secrets of the environment from Secrets Manager, loads the credentials and the workflows
# into n8n, and starts it. Nothing secret is written to a file that stays on the disk.
#
# Usage: deploy-n8n.sh <qa|prod> <region> <ECR registry> <n8n image tag> <internal load balancer> <mail address for the alerts, may be empty> <broker address>
set -euo pipefail

readonly ENVIRONMENT="$1" REGION="$2" REGISTRY="$3" N8N_TAG="$4" SERVICES_HOST="$5" MAIL_FROM="${6:-}" BROKER_ADDRESS="$7"
readonly NAME="meditrack-$ENVIRONMENT"
readonly SECRET_ID="$NAME/automation" BROKER_SECRET_ID="$NAME/broker"
readonly DIR=/opt/meditrack
export REGISTRY N8N_TAG AWS_REGION="$REGION" AWS_DEFAULT_REGION="$REGION"

say() { printf '\n== %s\n' "$1"; }
compose() { docker compose -f "$DIR/compose.yml" "$@"; }
n8n_exec() { compose exec -T n8n "$@"; }
healthy() { curl -s -f -m 10 --retry 30 --retry-delay 4 --retry-all-errors -o /dev/null "$1"; }

say "1/5 Reading the shared secrets"
# Written by the pipeline (infra/scripts/seed-secrets.sh): the webhook token MS-01 sends to n8n and
# the client secret with which n8n signs in to Keycloak as meditrack-n8n
secret="$(aws secretsmanager get-secret-value --secret-id "$SECRET_ID" --query SecretString --output text)"
# User and password of RabbitMQ, the same secret the broker host reads
broker_secret="$(aws secretsmanager get-secret-value --secret-id "$BROKER_SECRET_ID" --query SecretString --output text)"
# Keycloak and the services are reached through the internal load balancer, which routes by path
export MEDITRACK_KEYCLOAK_URL="http://$SERVICES_HOST" MEDITRACK_MS06_URL="http://$SERVICES_HOST"
export MEDITRACK_MS02_URL="http://$SERVICES_HOST"
export MEDITRACK_MAIL_FROM="$MAIL_FROM"

say "2/5 Pulling n8n $N8N_TAG"
aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
compose pull --quiet

say "3/5 Starting n8n"
compose up -d --wait n8n
healthy http://localhost:5678/healthz

say "4/5 Loading the credentials of the webhook, Keycloak, Kafka and RabbitMQ"
# Sent through the standard input, so the values never appear in a process list
printf '{"automation":%s,"broker":%s,"address":"%s"}' "$secret" "$broker_secret" "$BROKER_ADDRESS" |
    n8n_exec sh -c 'umask 077 && node -e "$0" && n8n import:credentials --input=/tmp/credentials.json
        status=$?; : > /tmp/credentials.json; exit $status' '
const fs = require("fs");
const { automation: s, broker: b, address } = JSON.parse(fs.readFileSync(0, "utf8"));
fs.writeFileSync("/tmp/credentials.json", JSON.stringify([
  { id: "meditrackHook001", name: "MediTrack webhook token", type: "httpHeaderAuth",
    data: { name: "X-MediTrack-Webhook-Token", value: s.webhook_token } },
  { id: "meditrackClient1", name: "MediTrack n8n client", type: "httpBasicAuth",
    data: { user: "meditrack-n8n", password: s.client_secret } },
  { id: "meditrackKafka01", name: "MediTrack Kafka", type: "kafka",
    data: { clientId: "meditrack-n8n", brokers: address + ":9092", ssl: false, authentication: false } },
  { id: "meditrackRabbit1", name: "MediTrack RabbitMQ", type: "rabbitmq",
    data: { hostname: address, port: 5672, username: b.username, password: b.password,
            vhost: "meditrack", ssl: false } },
]));
' >/dev/null
unset secret broker_secret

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
workflows were not loaded. Open the editor through a SSH tunnel through the bastion, create the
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
n8n_exec n8n publish:workflow --id=meditrackRefEvts
n8n_exec n8n publish:workflow --id=meditrackRefDlvr
compose restart n8n
healthy http://localhost:5678/healthz
compose ps --format 'table {{.Service}}\t{{.Status}}'
echo "n8n $N8N_TAG is running with the workflows published"
