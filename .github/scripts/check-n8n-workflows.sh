#!/usr/bin/env bash
# Fails when an exported n8n workflow carries a secret. A workflow may only name its credentials
# (id and name); the values live in n8n. It may not hold a literal password, token, secret or key,
# nor pinned data, which would copy real events (addresses, patient ids) into Git.
set -euo pipefail

status=0
for file in automation/n8n/workflows/*.json; do
    problems="$(jq -r '
        (.nodes[] | .name as $node | (.credentials // {}) | to_entries[]
            | select((.value | keys) - ["id", "name"] != [])
            | "\($node): the credential \(.key) holds more than its id and name"),
        (.nodes[] | .name as $node | .parameters | .. | objects | to_entries[]
            | select(.key | test("password|secret|token|apikey"; "i"))
            | select(.value | type == "string" and length > 0 and (startswith("=") | not))
            | "\($node): \(.key) has a literal value"),
        (select((.pinData // {}) != {}) | "pinned data must be removed before the export")
    ' "$file")"
    if [[ -n "$problems" ]]; then
        printf '%s\n' "$problems" | sed "s|^|$file: |" >&2
        status=1
    fi
done
[[ $status == 0 ]] && echo "The n8n workflows name their credentials and hold no secret"
exit "$status"
