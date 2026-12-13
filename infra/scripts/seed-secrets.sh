#!/usr/bin/env bash
# Writes the first value of the secrets that Terraform created empty: the key that signs the
# tokens of MS-01, the two values that MS-01 and n8n share, and the user name and password that
# MS-02 and MS-03 use on the database, and the user and password of RabbitMQ. An existing value
# is never replaced, so tokens and credentials survive every deployment. Nothing is printed.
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

# The user is created in the database by create-service-databases.sh with this password
for service in ms02 ms03; do
    if has_value "$NAME/$service-database"; then
        echo "Database user of $service: kept"
    else
        printf '{"username":"%s","password":"%s"}' "$service" "$(openssl rand -hex 24)" > "$work/$service.json"
        put "$NAME/$service-database" "$work/$service.json"
        echo "Database user of $service: created"
    fi
done

# Read by the broker host (RabbitMQ) and later by n8n
if has_value "$NAME/broker"; then
    echo "RabbitMQ user: kept"
else
    printf '{"username":"meditrack","password":"%s"}' "$(openssl rand -hex 24)" > "$work/broker.json"
    put "$NAME/broker" "$work/broker.json"
    echo "RabbitMQ user: created"
fi
