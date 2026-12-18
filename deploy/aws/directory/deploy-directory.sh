#!/usr/bin/env bash
# Starts the directory on its host and publishes to Secrets Manager what MS-01 needs from it:
# the certificate authority of LDAPS and the password of the account that registers patients.
#
# Usage: deploy-directory.sh <qa|prod> <region> <ECR registry> <image tag>
set -euo pipefail

readonly ENVIRONMENT="$1" REGION="$2" REGISTRY="$3" TAG="$4"
export REGISTRY TAG AWS_DEFAULT_REGION="$REGION"
cd "$(dirname "$0")"

aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
docker compose pull --quiet
docker compose up -d --wait --wait-timeout 600

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
umask 077
docker compose cp samba-ad:/var/lib/samba/private/tls/ca.crt "$work/ca.crt"
docker compose exec -T samba-ad cat /var/lib/samba/meditrack-secrets/registrar-password |
    tr -d '\r\n' > "$work/registrar"
python3 - "$work" <<'PY'
import json, pathlib, sys
work = pathlib.Path(sys.argv[1])
(work / "secret.json").write_text(json.dumps({
    "ca_certificate": (work / "ca.crt").read_text(),
    "registrar_password": (work / "registrar").read_text(),
}))
PY
aws secretsmanager put-secret-value --secret-id "meditrack-$ENVIRONMENT/directory" \
    --secret-string "file://$work/secret.json" >/dev/null
echo "The directory is running and its secret is up to date"
