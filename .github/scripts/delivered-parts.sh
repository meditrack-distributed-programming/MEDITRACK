#!/usr/bin/env bash
# Tells the pipeline which parts of the project are already in this branch, so a pull request that
# delivers the project piece by piece is not failed by tests of code that has not arrived yet.
#
# A service or the web client counts as delivered when its package.json and Dockerfile exist: send
# those two files in the last pull request of that part, and its tests start running with it.
#
# Output: key=value lines for GITHUB_OUTPUT. A readable list goes to GITHUB_STEP_SUMMARY.
set -euo pipefail
cd "$(dirname "$0")/../.."

summary="${GITHUB_STEP_SUMMARY:-/dev/stderr}"

has() { local path; for path in "$@"; do [[ -e $path ]] || return 1; done; }
note() { printf -- '- %s: %s\n' "$1" "$([[ $2 == true ]] && echo delivered || echo 'not here yet, its tests are skipped')" >> "$summary"; }

printf '### Parts of the project in this branch\n\n' >> "$summary"

npm=false; has package.json package-lock.json turbo.json && npm=true
gradle=false; has gradlew settings.gradle build.gradle && gradle=true

filters=() compile=()
declare -A delivered
for service in ms01-identity ms02-facilities ms03-referrals ms05-tracking ms06-notifications ms09-audit ms11-patients; do
    found=false
    if [[ $npm == true && $gradle == true ]] && has "services/$service/package.json" "services/$service/Dockerfile"; then
        found=true
        filters+=("--filter=meditrack-$service")
        compile+=(":services:$service:compileJava" ":services:$service:compileTestJava")
    fi
    delivered[$service]=$found
    note "$service" "$found"
done

web=false; [[ $npm == true ]] && has clients/web/package.json clients/web/Dockerfile && web=true
note "web client" "$web"

# The whole system can be started: end-to-end, load and stress tests. They start the services that
# deploy/ci/compose.yml runs (MS-01, MS-06 and the web client). MS-02 and MS-03 join that system
# through deploy/ci/compose.referrals.yml when both are in the branch; without them it still runs.
system=false
[[ ${delivered[ms01-identity]} == true && ${delivered[ms06-notifications]} == true && $web == true ]] &&
    has deploy/samba-ad/Dockerfile deploy/ci/compose.yml deploy/ci/compose.directory.yml \
        deploy/keycloak/realm/meditrack-realm.json deploy/keycloak/verify-realm.sh \
        tests/system/run.sh tests/load/run-load-test.sh \
        tests/stress/run-stress-test.sh && system=true
note "running system (end-to-end, load and stress tests)" "$system"

# Everything the deployment publishes
complete=false
[[ $system == true ]] &&
    has infra/terraform/envs/qa/main.tf infra/terraform/envs/prod/main.tf infra/scripts/ensure-buckets.sh \
        deploy/aws/directory/deploy-directory.sh deploy/aws/n8n/deploy-n8n.sh automation/n8n \
        clients/desktop/package.json clients/mobile/package.json && complete=true
note "everything the deployment needs" "$complete"

terraform=false; has infra/terraform && terraform=true

echo "web=$web"
echo "services=${filters[*]:-}"
echo "compile=${compile[*]:-}"
echo "system=$system"
echo "complete=$complete"
echo "terraform=$terraform"
