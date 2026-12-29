#!/usr/bin/env bash
# Starts Keycloak on this computer with the realm meditrack, federated with the local Samba AD.
#
# Usage: deploy/keycloak/start-local.sh
# The directory certificate and the password of svc-keycloak are read from Samba AD. The database
# password, the administrator password and the n8n client secret are new on every start, because
# Keycloak keeps nothing of its own: the realm is in this folder and the people in the directory.
# KEYCLOAK_N8N_CLIENT_SECRET, when given, is used instead of a new one (run-local.sh of n8n does it).
# The secrets of this run are written to build/keycloak (ignored by Git), readable only by you.
set -euo pipefail
cd "$(dirname "$0")/../.."
# Git Bash on Windows would rewrite the paths inside the containers
export MSYS_NO_PATHCONV=1

readonly OUT=build/keycloak
# The local environment, unless COMPOSE_FILE names other files (for example a test copy)
export COMPOSE_FILE="${COMPOSE_FILE:-deploy/compose/compose.yml}"
compose() { docker compose --profile keycloak "$@"; }
fail() { echo "ERROR: $1" >&2; exit 1; }
new_secret() { openssl rand -hex 24; }

mkdir -p "$OUT"
chmod 700 "$OUT"

echo "== Starting the directory"
compose up -d --wait samba-ad >/dev/null || fail "Samba AD did not start: docker compose logs samba-ad"
compose cp samba-ad:/var/lib/samba/private/tls/ca.crt "$OUT/directory-ca.crt" >/dev/null
chmod 644 "$OUT/directory-ca.crt"
KEYCLOAK_LDAP_BIND_PASSWORD="$(compose exec -T samba-ad cat /var/lib/samba/meditrack-secrets/keycloak-reader-password | tr -d '\r\n')"
[[ -n "$KEYCLOAK_LDAP_BIND_PASSWORD" ]] || fail "the directory has no svc-keycloak account; rebuild the Samba AD image"

KEYCLOAK_DB_PASSWORD="$(new_secret)"
KEYCLOAK_ADMIN_PASSWORD="$(new_secret)"
KEYCLOAK_N8N_CLIENT_SECRET="${KEYCLOAK_N8N_CLIENT_SECRET:-$(new_secret)}"
export KEYCLOAK_LDAP_BIND_PASSWORD KEYCLOAK_DB_PASSWORD KEYCLOAK_ADMIN_PASSWORD KEYCLOAK_N8N_CLIENT_SECRET
(umask 077
 printf '%s\n' "$KEYCLOAK_ADMIN_PASSWORD" > "$OUT/admin-password"
 printf '%s\n' "$KEYCLOAK_N8N_CLIENT_SECRET" > "$OUT/n8n-client-secret")

echo "== Starting Keycloak (the first start takes about a minute)"
# Recreated so that the database in memory and the realm start again from the files
compose up -d --wait --wait-timeout 300 --force-recreate --no-deps postgres-keycloak keycloak >/dev/null ||
    fail "Keycloak did not start: docker compose --profile keycloak logs keycloak"

echo "Keycloak is ready at ${KEYCLOAK_URL:-http://localhost:8180}"
echo "Administration console: user admin, password in $OUT/admin-password"
echo "Check the realm: deploy/keycloak/verify-realm.sh"
