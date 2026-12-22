#!/usr/bin/env bash
# Google Java Style for application Java under services/ (production and test sources):
#   1. Checkstyle with the Google checks: naming, Javadoc, imports and other conventions.
#   2. google-java-format (the formatter Spotless applies): formatting.
# Every finding fails. Versions are pinned in config/tools/tools.json. See config/checkstyle/README.md.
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
report_dir="${STYLE_REPORT_DIR:-$repo_root/build/reports/style}"
mkdir -p "$report_dir"
report="$report_dir/style.txt"
: > "$report"

file_list="$(mktemp)"
trap 'rm -f "$file_list"' EXIT
find "$source_root" -type d \( -name target -o -name build -o -name .git \) -prune -o \
    -type f \( -path '*/src/main/java/*.java' -o -path '*/src/test/java/*.java' \) -print \
    | LC_ALL=C sort > "$file_list"
if [[ ! -s "$file_list" ]]; then
    echo "SKIP: No Java sources found under $source_root." | tee "$report"
    exit 0
fi

checkstyle="$(python3 "$repo_root/scripts/tools.py" path checkstyle)"
formatter="$(python3 "$repo_root/scripts/tools.py" path google-java-format)"
# Java launcher @argfiles carry the file list without command-line length limits.
argfile="$(mktemp)"
trap 'rm -f "$file_list" "$argfile"' EXIT
sed 's/.*/"&"/' "$file_list" > "$argfile"

checkstyle_status=0
java -Dorg.checkstyle.google.severity=error \
    -Dorg.checkstyle.google.suppressionfilter.config="$repo_root/config/checkstyle/suppressions.xml" \
    -jar "$checkstyle" \
    -c "$repo_root/config/checkstyle/google_checks.xml" \
    -f xml -o "$report_dir/checkstyle.xml" "@$argfile" >/dev/null 2>"$report_dir/checkstyle.err" \
    || checkstyle_status=$?
python3 - "$report_dir/checkstyle.xml" >> "$report" <<'PY'
import sys, xml.etree.ElementTree as ET
for file in ET.parse(sys.argv[1]).getroot().iter("file"):
    for error in file.iter("error"):
        rule = error.get("source", "").rsplit(".", 1)[-1].removesuffix("Check")
        print(f'{file.get("name")}:{error.get("line")}:\tCheckstyle {rule}:\t{error.get("message")}')
PY
if [[ "$checkstyle_status" != 0 && ! -s "$report" ]]; then
    # A non-zero exit without findings is a processing error (e.g. a parse failure).
    cat "$report_dir/checkstyle.err" >> "$report"
fi

format_status=0
# google-java-format reads @argfile lines literally, so pass NUL-separated paths instead.
unformatted="$(tr '\n' '\0' < "$file_list" | xargs -0 java -jar "$formatter" --dry-run --set-exit-if-changed 2>&1)" \
    || format_status=$?
if [[ -n "$unformatted" ]]; then
    echo "$unformatted" | sed 's/$/:\tgoogle-java-format:\tnot formatted; run google-java-format (or Spotless apply)/' >> "$report"
fi

cat "$report"
echo "Style report: $report"
if [[ "$checkstyle_status" != 0 || "$format_status" != 0 ]]; then
    exit 1
fi
