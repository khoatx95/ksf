#!/usr/bin/env bash
# Run k6 performance scripts of services: services/<name>/performance/*.js.
# Each script must declare k6 thresholds (its pass/fail criteria, set by the service profile);
# a breached threshold fails. Scripts read the target from __ENV (e.g. BASE_URL), so this runs
# where the service is deployed or started. Usage reporting to Grafana is disabled.
# See config/k6/README.md.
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
report_dir="${PERFORMANCE_REPORT_DIR:-$repo_root/build/reports/performance}"
mkdir -p "$report_dir"

scripts=()
while IFS= read -r script; do scripts+=("$script"); done \
    < <(find "$source_root" -path '*/performance/*.js' -type f -not -path '*/node_modules/*' | LC_ALL=C sort)
if [[ ${#scripts[@]} -eq 0 ]]; then
    echo "SKIP: No k6 scripts under $source_root/*/performance/." | tee "$report_dir/performance.txt"
    exit 0
fi

k6="$(python3 "$repo_root/scripts/tools.py" path k6)"
export K6_NO_USAGE_REPORT=true
status=0
for script in "${scripts[@]}"; do
    relative="${script#"$source_root"/}"
    # A load test without thresholds measures but never fails: reject it.
    if ! "$k6" inspect "$script" 2>/dev/null | python3 -c 'import json,sys; sys.exit(0 if json.load(sys.stdin).get("thresholds") else 1)'; then
        echo "FAIL $relative: no k6 thresholds; declare pass/fail criteria in options.thresholds"
        status=2
        continue
    fi
    summary="$report_dir/$(echo "$relative" | tr '/' '_').summary.json"
    result=0
    "$k6" run --quiet --no-usage-report --summary-export "$summary" "$script" || result=$?
    case "$result" in
        0) echo "PASS $relative (summary: $summary)" ;;
        99) echo "FAIL $relative: thresholds breached (summary: $summary)"; status=$(( status > 1 ? status : 1 )) ;;
        *) echo "ERROR $relative: k6 exited with $result"; status=2 ;;
    esac
done
exit "$status"
