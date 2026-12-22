#!/usr/bin/env bash
# Scan dependencies of services under services/ for known vulnerabilities and licenses with the pinned Trivy.
# Gates (knowledge/decisions/DEC-002, DEC-008 Q6 and Q7): a CRITICAL or HIGH vulnerability with a
# fixed version, or a package whose licenses are all forbidden, fails unless a decided, unexpired
# exception accepts it (config/trivy/exceptions.json, config/trivy/license-exceptions.json). Other
# findings are reported only. Scan errors fail. See config/trivy/README.md.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ $# -gt 1 ]]; then
    echo "Usage: $0 [services-directory]" >&2
    exit 2
fi
source_root="${1:-$repo_root/services}"
if [[ ! -d "$source_root" ]]; then
    echo "Services directory does not exist: $source_root" >&2
    exit 2
fi
source_root="$(cd "$source_root" && pwd)"
report="${DEPENDENCIES_REPORT_FILE:-$repo_root/build/reports/dependencies/trivy.json}"
mkdir -p "$(dirname "$report")"

manifests="$(find "$source_root" -type d \( -name target -o -name build -o -name node_modules -o -name .git \) -prune -o \
    -type f \( -name pom.xml -o -name 'build.gradle' -o -name 'build.gradle.kts' -o -name '*.lockfile' \
    -o -name package-lock.json -o -name go.sum -o -name requirements.txt \) -print)"
if [[ -z "$manifests" ]]; then
    echo "SKIP: No dependency manifests found under $source_root." | tee "${report%.json}.txt"
    exit 0
fi

trivy="$(python3 "$repo_root/scripts/tools.py" path trivy)"
# The vulnerability database changes daily: the same dependencies can produce new findings
# tomorrow. The report records the database version it used.
"$trivy" fs --scanners vuln,license --cache-dir "$repo_root/.cache/trivy" --quiet \
    --skip-dirs '**/target' --skip-dirs '**/build' --skip-dirs '**/node_modules' \
    --format json --output "$report" --exit-code 0 "$source_root"
"$trivy" convert --format table "$report"
status=0
python3 "$repo_root/scripts/dependency-gate.py" "$report" || status=$?
echo "Dependency report: $report"
exit "$status"
