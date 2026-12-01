#!/usr/bin/env bash
# Runs ./gradlew and repeats it only when the download of a dependency failed (Maven Central
# answers 429 Too Many Requests to the shared addresses of GitHub Actions). A failed test or a
# compilation error is never repeated, so a real failure is not hidden.
#
# Usage: gradle-retry.sh <gradlew arguments>
set -uo pipefail

readonly ATTEMPTS=4
log="$(mktemp)"
trap 'rm -f "$log"' EXIT

for attempt in $(seq 1 "$ATTEMPTS"); do
    ./gradlew "$@" 2>&1 | tee "$log"
    status="${PIPESTATUS[0]}"
    (( status == 0 )) && exit 0
    if (( attempt < ATTEMPTS )) && grep -qE 'status code (429|5[0-9][0-9]) from server|Could not (GET|HEAD|resolve)|Read timed out|Connection reset' "$log"; then
        wait=$(( attempt * 30 ))
        echo "::warning::A dependency could not be downloaded; attempt $attempt of $ATTEMPTS, trying again in ${wait}s"
        sleep "$wait"
        continue
    fi
    exit "$status"
done
