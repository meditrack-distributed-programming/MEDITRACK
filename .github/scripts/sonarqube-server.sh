#!/usr/bin/env bash
# Starts SonarQube Community Build inside the job (deploy/sonarqube/compose.yml), waits until it is
# ready and creates an analysis token. It is used when the repository has no shared server
# configured (secrets SONAR_HOST_URL and SONAR_TOKEN). The server lives only as long as the job:
# the database password is random, the token is masked in the log and nothing is kept.
#
# It writes SONAR_HOST_URL and SONAR_TOKEN to $GITHUB_ENV, so the next steps scan against it.
# Usage: sonarqube-server.sh
set -euo pipefail

readonly URL="http://localhost:9000"
cd "$(dirname "$0")/../../deploy/sonarqube"

SONAR_DB_PASSWORD="$(openssl rand -hex 16)"
export SONAR_DB_PASSWORD

# --wait returns when the health checks of the database and of SonarQube pass ("status":"UP")
docker compose up -d --wait --wait-timeout 420

# A new server accepts the default administrator only through the API. The token it returns is what
# the scanner uses; the default password is of no use after the job, because the server is destroyed
token="$(curl -fsS -u admin:admin -X POST "$URL/api/user_tokens/generate" \
    --data-urlencode "name=pipeline-${GITHUB_RUN_ID:-local}" \
    --data-urlencode "type=GLOBAL_ANALYSIS_TOKEN" | jq -r .token)"
[[ -n "$token" && "$token" != null ]] || { echo "::error::SonarQube did not give an analysis token"; exit 1; }
echo "::add-mask::$token"

{
    echo "SONAR_HOST_URL=$URL"
    echo "SONAR_TOKEN=$token"
} >> "${GITHUB_ENV:?this script runs inside GitHub Actions}"
echo "SonarQube is ready at $URL (it lives only during this job)"
