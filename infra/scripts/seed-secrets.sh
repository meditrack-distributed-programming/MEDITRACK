#!/usr/bin/env bash
# Writes the first value of the secrets that Terraform created empty: the key that signs the
# tokens of MS-01 and the two values that MS-01 and n8n share. An existing value is never
# replaced, so tokens and credentials survive every deployment. Nothing is printed.
# (The secret of the directory is written by the directory host.)
#
# Usage: seed-secrets.sh <qa|prod>
set -euo pipefail

readonly NAME="meditrack-$1"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
umask 077

has_value() { aws secretsmanager get-secret-value --secret-id "$1" >/dev/null 2>&1; }
put() { aws secretsmanager put-secret-value --secret-id "$1" --secret-string "file://$2" >/dev/null; }

if has_value "$NAME/signing-key"; then
    echo "Signing key: kept"
else
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$work/key.pem" 2>/dev/null
    put "$NAME/signing-key" "$work/key.pem"
    echo "Signing key: created"
fi

if has_value "$NAME/automation"; then
    echo "Automation secrets: kept"
else
    printf '{"webhook_token":"%s","client_secret":"%s"}' \
        "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > "$work/automation.json"
    put "$NAME/automation" "$work/automation.json"
    echo "Automation secrets: created"
fi
