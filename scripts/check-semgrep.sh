#!/usr/bin/env bash
# Scan application sources under services/ with the repository's Semgrep rules
# (config/semgrep/rules). Fails on any finding; inline nosemgrep comments are ignored, so no finding
# can be suppressed without changing a rule. A rule that times out or a file Semgrep cannot analyze
# fails the scan too (exit 2): scanner failures block (DEC-008). SEMGREP_TIMEOUT sets the seconds per
# rule and file (default 30). See config/semgrep/README.md.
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
report="${SEMGREP_REPORT_FILE:-$repo_root/build/reports/semgrep/semgrep.json}"
mkdir -p "$(dirname "$report")"
report="$(cd "$(dirname "$report")" && pwd)/$(basename "$report")"

# Sources and configuration the rules target; build output is out of scope.
targets="$(find "$source_root" -type d \( -name target -o -name build -o -name node_modules -o -name .git \) -prune -o \
    -type f \( -name '*.java' -o -name '*.yml' -o -name '*.yaml' -o -name '*.properties' \) -print | LC_ALL=C sort)"
if [[ -z "$targets" ]]; then
    echo "SKIP: No Java, YAML or properties files found under $source_root." | tee "${report%.json}.txt"
    exit 0
fi

status=0
# The repository is mounted read-only in the container: the JSON report goes to stdout.
"$repo_root/scripts/semgrep.sh" --mount "$source_root" -- scan \
    --config "$repo_root/config/semgrep/rules" \
    --error --no-git-ignore --disable-nosem --timeout "${SEMGREP_TIMEOUT:-30}" --json --quiet \
    "$source_root" > "$report" || status=$?
python3 "$repo_root/scripts/semgrep-report.py" "$report" || status=$((status == 0 ? 2 : status))
echo "Semgrep report: $report"
# Semgrep exits 1 for findings with --error, and 2+ for errors.
exit "$status"
