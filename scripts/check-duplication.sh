#!/usr/bin/env bash
# Report duplicated production Java (DRY) under services/ with PMD's copy/paste detector.
# REPORT-ONLY: CPD has no default threshold and none is decided (DEC-001), so duplicates of
# CPD_MINIMUM_TOKENS (default 100, the value in PMD's CPD documentation) are listed, not failed.
# Similar code may still represent different business knowledge; see config/pmd/README.md.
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
report="${CPD_REPORT_FILE:-$repo_root/build/reports/pmd/duplication.txt}"
mkdir -p "$(dirname "$report")"
file_list="$(mktemp)"
trap 'rm -f "$file_list"' EXIT
find "$source_root" -type d \( -name target -o -name build -o -name .git \) -prune -o \
    -type f -path '*/src/main/java/*.java' -print | LC_ALL=C sort > "$file_list"
if [[ ! -s "$file_list" ]]; then
    echo "SKIP: No production Java sources found under $source_root." | tee "$report"
    exit 0
fi
status=0
"$repo_root/scripts/pmd.sh" cpd --language java --minimum-tokens "${CPD_MINIMUM_TOKENS:-100}" \
    --file-list "$file_list" --format text --no-fail-on-violation > "$report" || status=$?
if [[ ! -s "$report" ]]; then
    echo "No duplication of ${CPD_MINIMUM_TOKENS:-100} tokens or more." > "$report"
fi
cat "$report"
echo "Duplication report (report-only): $report"
exit "$status"
