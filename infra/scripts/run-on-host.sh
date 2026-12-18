#!/usr/bin/env bash
# Runs one deployment script on a private host through AWS Systems Manager (no SSH). The files
# are handed over through the private artifacts bucket. Waits for the result and prints it.
#
# Usage: run-on-host.sh <instance id> <artifacts bucket> <local folder> <script> [arguments...]
# WAIT_FOR_DOCKER=false skips the wait for Docker, for a host that does not run containers (the bastion).
set -euo pipefail

readonly INSTANCE="$1" BUCKET="$2" FOLDER="$3" SCRIPT="$4"
shift 4
prefix="deploy/${GITHUB_SHA:-manual}/$(basename "$FOLDER")"
aws s3 sync "$FOLDER" "s3://$BUCKET/$prefix" --only-show-errors

# A new host needs a few minutes to register and to install Docker
for _ in $(seq 1 40); do
    online="$(aws ssm describe-instance-information \
        --filters "Key=InstanceIds,Values=$INSTANCE" \
        --query 'InstanceInformationList[0].PingStatus' --output text 2>/dev/null || true)"
    [[ "$online" == Online ]] && break
    sleep 15
done
[[ "$online" == Online ]] || { echo "::error::$INSTANCE is not registered in Systems Manager"; exit 1; }

wait_for_docker='for i in $(seq 1 60); do docker compose version >/dev/null 2>&1 && break; sleep 10; done'
[[ "${WAIT_FOR_DOCKER:-true}" == true ]] || wait_for_docker=':'
arguments=""
for argument in "$@"; do arguments+=" $(printf '%q' "$argument")"; done
parameters="$(jq -n --arg bucket "$BUCKET" --arg prefix "$prefix" --arg wait "$wait_for_docker" --arg run "bash /opt/meditrack/$SCRIPT$arguments" '{
    executionTimeout: ["1800"],
    commands: [
        "set -eu",
        $wait,
        "install -d -m 700 /opt/meditrack",
        "aws s3 sync s3://\($bucket)/\($prefix) /opt/meditrack --only-show-errors",
        $run
    ]}')"
command="$(aws ssm send-command --instance-ids "$INSTANCE" --document-name AWS-RunShellScript \
    --parameters "$parameters" --query Command.CommandId --output text)"
echo "Systems Manager command $command on $INSTANCE"

status=Pending
for _ in $(seq 1 120); do
    sleep 10
    status="$(aws ssm get-command-invocation --command-id "$command" --instance-id "$INSTANCE" \
        --query Status --output text 2>/dev/null || echo Pending)"
    case "$status" in Pending|InProgress|Delayed) ;; *) break ;; esac
done
aws ssm get-command-invocation --command-id "$command" --instance-id "$INSTANCE" \
    --query '[StandardOutputContent, StandardErrorContent]' --output text
echo "Status: $status"
[[ "$status" == Success ]]
