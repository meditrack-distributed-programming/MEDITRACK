#!/usr/bin/env bash
# Saves the result of the analysis as files (the report the course asks for) and shows the ratings in
# the summary of the run: for each SonarQube project, the Quality Gate and the main measures.
# The files go to sonar-report/ so the job can upload them as an artifact.
#
# Usage: sonarqube-report.sh <project key>...   (SONAR_HOST_URL and SONAR_TOKEN in the environment)
set -euo pipefail

: "${SONAR_HOST_URL:?SONAR_HOST_URL is not set}" "${SONAR_TOKEN:?SONAR_TOKEN is not set}"
readonly OUT="sonar-report"
# Size, complexity, duplication, coverage, defects and the A to E ratings of the course
readonly METRICS="ncloc,files,functions,classes,complexity,cognitive_complexity,duplicated_lines_density,comment_lines_density,coverage,line_coverage,branch_coverage,bugs,vulnerabilities,security_hotspots,code_smells,sqale_index,sqale_debt_ratio,security_rating,reliability_rating,sqale_rating"
mkdir -p "$OUT"

# The ratings come as 1.0 to 5.0; the interface shows them as A to E
rating() { case "${1%%.*}" in 1) echo A ;; 2) echo B ;; 3) echo C ;; 4) echo D ;; 5) echo E ;; *) echo "-" ;; esac; }
api() { curl -fsS -u "$SONAR_TOKEN:" "$SONAR_HOST_URL/api/$1"; }

{
    echo "### SonarQube (SAST)"
    echo
} >> "${GITHUB_STEP_SUMMARY:-/dev/null}"

for project in "$@"; do
    api "qualitygates/project_status?projectKey=$project" > "$OUT/$project-quality-gate.json"
    api "measures/component?component=$project&metricKeys=$METRICS" > "$OUT/$project-measures.json"
    api "issues/search?componentKeys=$project&resolved=false&ps=500" > "$OUT/$project-issues.json"
    # An analysis token may send results but not list the hotspots (403). Their number is still in the
    # measures (security_hotspots), so the list is kept when the token allows it and skipped when not
    api "hotspots/search?project=$project&ps=500" > "$OUT/$project-hotspots.json" || {
        echo "::notice::This token cannot list the hotspots of $project; their number is in $project-measures.json"
        echo '{}' > "$OUT/$project-hotspots.json"
    }

    gate="$(jq -r .projectStatus.status "$OUT/$project-quality-gate.json")"
    measure() { jq -r --arg m "$1" '.component.measures[] | select(.metric == $m) | .value' "$OUT/$project-measures.json" | head -n 1; }
    {
        echo "**$project**: Quality Gate **$gate**"
        echo
        echo "| Measure | Value |"
        echo "|---|---|"
        echo "| Lines of code | $(measure ncloc) |"
        echo "| Coverage | $(measure coverage) % |"
        echo "| Duplicated lines | $(measure duplicated_lines_density) % |"
        echo "| Bugs / Vulnerabilities / Hotspots / Smells | $(measure bugs) / $(measure vulnerabilities) / $(measure security_hotspots) / $(measure code_smells) |"
        echo "| Security / Reliability / Maintainability | $(rating "$(measure security_rating)") / $(rating "$(measure reliability_rating)") / $(rating "$(measure sqale_rating)") |"
        echo
    } >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
    echo "$project: Quality Gate $gate"
done
