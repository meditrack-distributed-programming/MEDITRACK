#!/usr/bin/env bash
# Deploys one version of MediTrack on the application host. GitHub Actions runs it through AWS
# Systems Manager, so the host needs no SSH. Every secret is read on the host from AWS (database
# password and the n8n secrets in Secrets Manager) or from the directory volume, and kept in /opt/meditrack (mode 700).
#
# Usage: deploy.sh <qa|prod> <ECR registry> <image tag>
set -euo pipefail

readonly ENVIRONMENT="$1" REGISTRY="$2" TAG="$3"
readonly NAME="meditrack-$ENVIRONMENT"
readonly DIR=/opt/meditrack
readonly SECRETS="$DIR/secrets"
export REGISTRY TAG

say() { printf '\n== %s\n' "$1"; }
compose() { docker compose -f "$DIR/docker-compose.yml" "$@"; }

install -d -m 700 "$DIR" "$SECRETS"
# Compose reads this file in every command; the real settings are written in step 4
(umask 077 && touch "$DIR/ms01.env")
imds_token="$(curl -sf -X PUT http://169.254.169.254/latest/api/token \
    -H 'X-aws-ec2-metadata-token-ttl-seconds: 300')"
AWS_REGION="$(curl -sf -H "X-aws-ec2-metadata-token: $imds_token" \
    http://169.254.169.254/latest/meta-data/placement/region)"
export AWS_REGION AWS_DEFAULT_REGION="$AWS_REGION"
export NOTICES_TABLE="$NAME-notifications"

say "1/5 Pulling version $TAG"
aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
compose pull --quiet
# The page that answered the load balancer before the first deployment
docker rm -f placeholder >/dev/null 2>&1 || true

say "2/5 Starting the directory"
compose up -d --wait samba-ad
compose cp samba-ad:/var/lib/samba/private/tls/ca.crt "$SECRETS/ldap-ca.crt"
chmod 644 "$SECRETS/ldap-ca.crt"
registrar_password="$(compose exec -T samba-ad \
    cat /var/lib/samba/meditrack-secrets/registrar-password | tr -d '\r\n')"

say "3/5 Reading the database and the public address"
read -r db_host db_port db_secret < <(aws rds describe-db-instances \
    --db-instance-identifier "$NAME-ms01" \
    --query 'DBInstances[0].[Endpoint.Address,Endpoint.Port,MasterUserSecret.SecretArn]' \
    --output text)
db_credentials="$(aws secretsmanager get-secret-value --secret-id "$db_secret" \
    --query SecretString --output text)"
db_user="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["username"])' <<<"$db_credentials")"
db_password="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["password"])' <<<"$db_credentials")"
public_host="$(aws elbv2 describe-load-balancers --names "$NAME-public" \
    --query 'LoadBalancers[0].DNSName' --output text)"

# n8n runs on its own host (deploy-n8n.sh): without it the events wait in the outbox
n8n_settings=""
n8n_ip="$(aws ec2 describe-instances \
    --filters "Name=tag:Name,Values=$NAME-n8n-app" "Name=instance-state-name,Values=running" \
    --query 'Reservations[0].Instances[0].PrivateIpAddress' --output text)"
if [[ -n "$n8n_ip" && "$n8n_ip" != "None" ]] &&
    automation="$(aws secretsmanager get-secret-value --secret-id "$NAME/automation" \
        --query SecretString --output text 2>/dev/null)"; then
    n8n_webhook_token="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["webhook_token"])' <<<"$automation")"
    n8n_client_secret="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["client_secret"])' <<<"$automation")"
    n8n_settings="N8N_WEBHOOK_URL=http://$n8n_ip:5678/webhook/meditrack
N8N_WEBHOOK_TOKEN=$n8n_webhook_token
N8N_CLIENT_SECRET=$n8n_client_secret"
else
    echo "n8n is not deployed yet: patient emails will wait in the outbox"
fi

# The signing key of the tokens is created once and kept, so tokens survive a deployment
if [[ ! -s "$SECRETS/jwt-private.pem" ]]; then
    (umask 077 && openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 \
        -out "$SECRETS/jwt-private.pem" 2>/dev/null)
fi
# One line with literal \n, as MS-01 accepts it
jwt_key="$(awk 'BEGIN { ORS = "\\n" } { print }' "$SECRETS/jwt-private.pem")"

say "4/5 Writing the settings of MS-01"
(umask 077 && cat > "$DIR/ms01.env" <<EOF
DB_URL=jdbc:postgresql://$db_host:$db_port/ms01
DB_USERNAME=$db_user
DB_PASSWORD=$db_password
FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed
LDAP_URL=ldaps://samba-ad:636
LDAP_CA_CERTIFICATE=/run/meditrack/ldap-ca.crt
LDAP_REGISTRAR_PASSWORD=$registrar_password
JWT_PRIVATE_KEY=$jwt_key
REGISTRATION_VERIFICATION_URL=http://$public_host/api/v1/auth/verify
MEDITRACK_CORS_ALLOWED_ORIGINS=http://$public_host,app://meditrack
MEDITRACK_OUTBOX_WEBHOOK_READ_TIMEOUT=90s
${n8n_settings}
EOF
)
unset db_password db_credentials registrar_password jwt_key automation \
    n8n_webhook_token n8n_client_secret n8n_settings

say "5/5 Starting the services"
compose up -d --wait --remove-orphans
curl -sf -o /dev/null http://localhost/health
curl -sf -o /dev/null http://localhost/.well-known/jwks.json
docker image prune -f >/dev/null
compose ps --format 'table {{.Service}}\t{{.Status}}'
echo "MediTrack $TAG is running at http://$public_host"
