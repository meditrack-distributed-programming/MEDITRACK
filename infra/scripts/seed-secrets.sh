#!/usr/bin/env bash
# Writes the first value of the secrets that Terraform created empty: the two values that MS-01,
# n8n and Keycloak share, the user name and password that MS-02, MS-03, MS-05, MS-09, MS-11 and Keycloak
# use on the database, the user and password of RabbitMQ, the RabbitMQ user with which MS-05 publishes
# the live alerts, the password of the administrator of Keycloak, and the token that MS-01 sends to the
# internal routes of MS-11.
# An existing value is never replaced, so tokens and credentials survive every deployment.
# Nothing secret is printed. (The secret of the directory is written by the directory host.)
#
# The one exception is synthetic-users: it follows SYNTHETIC_USERS_SECRET, a secret of the GitHub
# environment, so the synthetic users keep the same passwords after a lab restart. Without it the
# directory gives them random passwords, as before.
#
# Usage: seed-secrets.sh <qa|prod>
set -euo pipefail

readonly NAME="meditrack-$1"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
umask 077

has_value() { aws secretsmanager get-secret-value --secret-id "$1" >/dev/null 2>&1; }
put() { aws secretsmanager put-secret-value --secret-id "$1" --secret-string "file://$2" >/dev/null; }

# webhook_token: MS-01 -> n8n. client_secret: n8n signs in to Keycloak as meditrack-n8n
if has_value "$NAME/automation"; then
    echo "Automation secrets: kept"
else
    printf '{"webhook_token":"%s","client_secret":"%s"}' \
        "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > "$work/automation.json"
    put "$NAME/automation" "$work/automation.json"
    echo "Automation secrets: created"
fi

# The user is created in the database by create-service-databases.sh with this password
for service in ms02 ms03 ms05 ms09 ms11 keycloak; do
    if has_value "$NAME/$service-database"; then
        echo "Database user of $service: kept"
    else
        printf '{"username":"%s","password":"%s"}' "$service" "$(openssl rand -hex 24)" > "$work/$service.json"
        put "$NAME/$service-database" "$work/$service.json"
        echo "Database user of $service: created"
    fi
done

# token: MS-01 -> MS-11 (/internal/v1/patients), when a patient registers (US-63)
if has_value "$NAME/ms11-internal"; then
    echo "MS-11 internal token: kept"
else
    printf '{"token":"%s"}' "$(openssl rand -hex 32)" > "$work/ms11-internal.json"
    put "$NAME/ms11-internal" "$work/ms11-internal.json"
    echo "MS-11 internal token: created"
fi

# Read by the broker host (RabbitMQ) and later by n8n
if has_value "$NAME/broker"; then
    echo "RabbitMQ user: kept"
else
    printf '{"username":"meditrack","password":"%s"}' "$(openssl rand -hex 24)" > "$work/broker.json"
    put "$NAME/broker" "$work/broker.json"
    echo "RabbitMQ user: created"
fi

# MS-05 -> RabbitMQ (MQTT): it may only publish the live alerts. Read by MS-05 and by the broker
# host, which creates the user. Letters and digits only: the broker puts it in a JSON file with sed
if has_value "$NAME/ms05-mqtt"; then
    echo "MS-05 MQTT user: kept"
else
    printf '{"username":"ms05-mqtt","password":"%s"}' "$(openssl rand -hex 24)" > "$work/ms05-mqtt.json"
    put "$NAME/ms05-mqtt" "$work/ms05-mqtt.json"
    echo "MS-05 MQTT user: created"
fi

# Administrator of Keycloak (user admin). The console is not published: the realm changes in Git
# (deploy/keycloak/realm)
if has_value "$NAME/keycloak"; then
    echo "Keycloak administrator: kept"
else
    printf '{"admin_password":"%s"}' "$(openssl rand -hex 24)" > "$work/keycloak.json"
    put "$NAME/keycloak" "$work/keycloak.json"
    echo "Keycloak administrator: created"
fi

if [[ -z "${SYNTHETIC_USERS_SECRET:-}" ]]; then
    echo "Synthetic users: no SYNTHETIC_USERS_SECRET, the directory keeps random passwords"
else
    current="$(aws secretsmanager get-secret-value --secret-id "$NAME/synthetic-users" \
        --query SecretString --output text 2>/dev/null || true)"
    if [[ "$current" == "$SYNTHETIC_USERS_SECRET" ]]; then
        echo "Synthetic users: kept"
    else
        printf '%s' "$SYNTHETIC_USERS_SECRET" > "$work/synthetic-users"
        put "$NAME/synthetic-users" "$work/synthetic-users"
        echo "Synthetic users: updated"
    fi
    unset current
fi
