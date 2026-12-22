#!/usr/bin/env bash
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
report="${PMD_REPORT_FILE:-$repo_root/build/reports/pmd/structure.txt}"
xml_report="${report%.txt}.xml"
if [[ "$xml_report" == "$report" ]]; then
    xml_report="$report.raw.xml"
fi
mkdir -p "$(dirname "$report")"
: > "$xml_report"
file_list="$(mktemp)"
trap 'rm -f "$file_list"' EXIT

# Standard Maven/Gradle production source layout, including nested modules.
# Build output and tests are outside this check's scope.
find "$source_root" -type d \( -name target -o -name build -o -name .git \) -prune -o \
    -type f -path '*/src/main/java/*.java' -print | LC_ALL=C sort > "$file_list"
if [[ ! -s "$file_list" ]]; then
    echo "SKIP: No production Java sources found under $source_root." | tee "$report"
    exit 0
fi

set -- check \
    --file-list "$file_list" \
    --rulesets "$repo_root/config/pmd/structure.xml,$repo_root/config/pmd/principles.xml,$repo_root/config/pmd/standards.xml" \
    --format xml --show-suppressed --report-file "$xml_report" \
    --no-cache --no-progress --threads 1
if [[ -n "${PMD_AUX_CLASSPATH:-}" ]]; then
    set -- "$@" --aux-classpath "$PMD_AUX_CLASSPATH"
fi
status=0
: > "$report"
"$repo_root/scripts/pmd.sh" "$@" || status=$?
if [[ "$status" == 0 || "$status" == 4 || "$status" == 5 ]]; then
    pmd_status="$status"
    status=0
    python3 "$repo_root/scripts/pmd-report.py" "$xml_report" "$report" || status=$?
    # Approved findings may turn PMD's 4 into success, never a processing error.
    if [[ "$pmd_status" == 5 ]]; then status=5; fi
fi
if [[ -f "$report" ]]; then
    cat "$report"
fi
echo "PMD report: $report"
echo "PMD raw report (including suppressions): $xml_report"
exit "$status"
