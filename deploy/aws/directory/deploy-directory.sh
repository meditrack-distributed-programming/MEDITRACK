#!/usr/bin/env bash
# Starts the directory on its host and publishes to Secrets Manager what MS-01 and Keycloak need
# from it: the certificate authority of LDAPS, the password of the account that registers
# patients (MS-01) and the password of the read-only account svc-keycloak (Keycloak).
#
# The synthetic users get fixed passwords when the secret synthetic-users has a value (written by
# infra/scripts/seed-secrets.sh); it reaches the container through the environment, never through
# the command line of Systems Manager.
#
# Usage: deploy-directory.sh <qa|prod> <region> <ECR registry> <image tag>
set -euo pipefail

readonly ENVIRONMENT="$1" REGION="$2" REGISTRY="$3" TAG="$4"
export REGISTRY TAG AWS_DEFAULT_REGION="$REGION"
cd "$(dirname "$0")"

SYNTHETIC_USERS_SECRET="$(aws secretsmanager get-secret-value --secret-id "meditrack-$ENVIRONMENT/synthetic-users" \
    --query SecretString --output text 2>/dev/null || true)"
export SYNTHETIC_USERS_SECRET

aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
docker compose pull --quiet
docker compose up -d --wait --wait-timeout 600

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
umask 077
docker compose cp samba-ad:/var/lib/samba/private/tls/ca.crt "$work/ca.crt"
for account in registrar keycloak-reader; do
    docker compose exec -T samba-ad cat "/var/lib/samba/meditrack-secrets/$account-password" |
        tr -d '\r\n' > "$work/$account"
done
python3 - "$work" <<'PY'
import json, pathlib, sys
work = pathlib.Path(sys.argv[1])
(work / "secret.json").write_text(json.dumps({
    "ca_certificate": (work / "ca.crt").read_text(),
    "registrar_password": (work / "registrar").read_text(),
    "keycloak_reader_password": (work / "keycloak-reader").read_text(),
}))
PY
aws secretsmanager put-secret-value --secret-id "meditrack-$ENVIRONMENT/directory" \
    --secret-string "file://$work/secret.json" >/dev/null
echo "The directory is running and its secret is up to date"
