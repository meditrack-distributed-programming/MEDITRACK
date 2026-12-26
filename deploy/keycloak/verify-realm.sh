#!/usr/bin/env bash
# Checks the realm meditrack of a running Keycloak: the sign-in of a person with authorization
# code + PKCE, the token of n8n and the refusal of a wrong password. Passwords and tokens are
# never printed, only the claims that the services read. The subject (sub) of a person is the
# objectGUID of the directory, which stays the same when Keycloak starts again.
#
# Usage: deploy/keycloak/verify-realm.sh
#   KEYCLOAK_URL              default http://localhost:8180
#   VERIFY_WEB_URL            address of the web client that the realm accepts (KC_WEB_URL);
#                             default http://localhost:5173
#   VERIFY_PHYSICIAN_PASSWORD password of physician01; by default read from the local Samba AD
#   VERIFY_N8N_SECRET         secret of meditrack-n8n; by default read from build/keycloak
#   VERIFY_PHYSICIAN_GUID     objectGUID of physician01; by default read from the local Samba AD
#   VERIFY_API_URL            optional; when given, the token of physician01 is also sent to
#                             MS-02, MS-03 and MS-06 behind this address (the web client)
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1

readonly KEYCLOAK_URL="${KEYCLOAK_URL:-http://localhost:8180}"
readonly ISSUER="$KEYCLOAK_URL/realms/meditrack"
readonly OIDC="$ISSUER/protocol/openid-connect"
readonly REDIRECT="${VERIFY_WEB_URL:-http://localhost:5173}/callback"
failures=0

export COMPOSE_FILE="${COMPOSE_FILE:-deploy/compose/compose.yml}"
if [[ -z "${VERIFY_PHYSICIAN_PASSWORD:-}" ]]; then
    VERIFY_PHYSICIAN_PASSWORD="$(docker compose exec -T samba-ad \
        cat /var/lib/samba/meditrack-secrets/synthetic-users.csv | tr -d '\r' |
        awk -F, '$1 == "physician01" { print $2 }')"
fi
if [[ -z "${VERIFY_PHYSICIAN_GUID:-}" ]]; then
    VERIFY_PHYSICIAN_GUID="$(docker compose exec -T samba-ad \
        ldbsearch -H /var/lib/samba/private/sam.ldb '(sAMAccountName=physician01)' objectGUID |
        tr -d '\r' | awk '$1 == "objectGUID:" { print $2 }')"
fi
if [[ -z "${VERIFY_N8N_SECRET:-}" ]]; then
    VERIFY_N8N_SECRET="$(tr -d '\r\n' < build/keycloak/n8n-client-secret)"
fi

result() {    # <PASS|FAIL> <description>
    echo "$1  $2"
    [[ "$1" == PASS ]] || failures=$((failures + 1))
}

# claims <token>: the payload of a JWT, as JSON
claims() {
    node -e 'const p = process.argv[1].split(".")[1];
             process.stdout.write(Buffer.from(p, "base64url").toString())' "$1"
}

# claim <json> <expression on c>: evaluates the expression on the claims, for example c.scope
claim() {
    node -e 'const c = JSON.parse(process.argv[1]); const v = eval(process.argv[2]);
             process.stdout.write(typeof v === "string" ? v : JSON.stringify(v))' "$1" "$2"
}

# authorization_code <username> <password>: signs in like a browser and prints the code, if any
authorization_code() {
    local jar page action location
    jar="$(mktemp)"
    page="$(curl -s -c "$jar" -b "$jar" "$OIDC/auth?client_id=meditrack-web&response_type=code&scope=openid&redirect_uri=$REDIRECT&code_challenge=$challenge&code_challenge_method=S256&state=verify")"
    action="$(printf '%s' "$page" | grep -o 'action="[^"]*"' | head -1 | sed 's/^action="//; s/"$//; s/&amp;/\&/g')"
    location="$(curl -s -o /dev/null -w '%{redirect_url}' -c "$jar" -b "$jar" \
        --data-urlencode "username=$1" --data-urlencode "password=$2" "$action")"
    rm -f "$jar"
    printf '%s' "$location" | sed -n 's/.*[?&]code=\([^&]*\).*/\1/p'
}

access_token() {    # <response of the token endpoint>
    node -e 'process.stdout.write(JSON.parse(process.argv[1]).access_token || "")' "$1"
}

verifier="$(openssl rand -hex 32)"
challenge="$(printf '%s' "$verifier" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')"

echo "== 1. physician01 signs in with authorization code + PKCE"
code="$(authorization_code physician01 "$VERIFY_PHYSICIAN_PASSWORD")"
token=""
if [[ -n "$code" ]]; then
    token="$(access_token "$(curl -s "$OIDC/token" -d grant_type=authorization_code \
        -d client_id=meditrack-web -d "code=$code" -d "redirect_uri=$REDIRECT" -d "code_verifier=$verifier")")"
fi
person_token="$token"
if [[ -n "$token" ]]; then
    c="$(claims "$token")"
    echo "claims: $(claim "$c" '({iss: c.iss, aud: c.aud, sub: c.sub, preferred_username: c.preferred_username,
        roles: c.roles, facility_id: c.facility_id, lifetime_s: c.exp - c.iat})')"
    [[ "$(claim "$c" 'c.iss')" == "$ISSUER" && "$(claim "$c" '[].concat(c.aud).includes("meditrack-api")')" == true &&
       "$(claim "$c" 'c.roles.includes("ORIGINATING_PHYSICIAN")')" == true &&
       "$(claim "$c" 'c.facility_id')" == center-a && "$(claim "$c" 'c.exp - c.iat')" == 900 ]] &&
        result PASS "person token with roles, facility_id and audience, 15 minutes" ||
        result FAIL "person token does not have the expected claims"
    [[ -n "$VERIFY_PHYSICIAN_GUID" && "$(claim "$c" 'c.sub')" == "$VERIFY_PHYSICIAN_GUID" ]] &&
        result PASS "sub of the person is its objectGUID in the directory" ||
        result FAIL "sub of the person is not its objectGUID ($VERIFY_PHYSICIAN_GUID)"
else
    result FAIL "physician01 could not sign in"
fi

echo "== 2. n8n gets a service token"
token="$(access_token "$(curl -s "$OIDC/token" -d grant_type=client_credentials \
    -d client_id=meditrack-n8n --data-urlencode "client_secret=$VERIFY_N8N_SECRET")")"
if [[ -n "$token" ]]; then
    c="$(claims "$token")"
    echo "claims: $(claim "$c" '({iss: c.iss, aud: c.aud, sub: c.sub, scope: c.scope, lifetime_s: c.exp - c.iat})')"
    [[ "$(claim "$c" 'c.sub')" == service:n8n &&
       "$(claim "$c" '["notifications:create", "notifications:escalate", "facilities:read"]
           .every(s => c.scope.split(" ").includes(s))')" == true &&
       "$(claim "$c" '[].concat(c.aud).includes("meditrack-api")')" == true &&
       "$(claim "$c" 'c.exp - c.iat')" == 300 ]] &&
        result PASS "service token with sub service:n8n, the three scopes and audience, 5 minutes" ||
        result FAIL "service token does not have the expected claims"
else
    result FAIL "n8n got no token"
fi

echo "== 3. A wrong password is refused"
if [[ -z "$(authorization_code physician01 "wrong-$(openssl rand -hex 8)")" ]]; then
    result PASS "no authorization code for a wrong password"
else
    result FAIL "a wrong password received an authorization code"
fi

if [[ -n "${VERIFY_API_URL:-}" ]]; then
    echo "== 4. The services accept the token of Keycloak"
    for path in /api/v1/facilities /api/v1/referrals /api/v1/notifications; do
        status="$(curl -s -o /dev/null -w '%{http_code}' -m 20 -H "Authorization: Bearer $person_token" "$VERIFY_API_URL$path")"
        [[ "$status" == 200 ]] && result PASS "GET $path answers 200" || result FAIL "GET $path answers $status"
    done
fi

echo
if (( failures == 0 )); then echo "All checks passed"; else echo "$failures check(s) failed"; exit 1; fi
