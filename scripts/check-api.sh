#!/usr/bin/env bash
# Verify API and event contracts of services: documents under services/<name>/api/ whose top level
# declares `openapi:` (OpenAPI) or `asyncapi:` (AsyncAPI, DEC-003).
#   1. Spectral lint (config/spectral/ruleset.yaml): errors fail.
#   2. Compatibility gate, also for GraphQL schemas, services/<name>/api/*.graphqls (PRD-024 FR-008) (knowledge/decisions/DEC-002 and DEC-003, scripts/api-compatibility.py):
#      openapi-diff or @asyncapi/diff against the base version. Incompatible changes and removed
#      contracts fail unless a decided record approves that exact change
#      (config/spectral/breaking-changes.json). New documents, such as a new major version
#      openapi-v2.yaml, are not compared. AsyncAPI payload changes that break the other side of a
#      channel fail (DEC-011 Q2); other changes @asyncapi/diff cannot classify are reported.
# Base versions come from API_BASE_DIR (a services tree), or from the Git ref API_BASE_REF
# (default origin/main); an unresolvable ref is an error. See config/spectral/README.md.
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
report_dir="${API_REPORT_DIR:-$repo_root/build/reports/api}"
mkdir -p "$report_dir"

specs=()
while IFS= read -r file; do
    if grep -qE '^((openapi|asyncapi):|[[:space:]]*"(openapi|asyncapi)"[[:space:]]*:)' "$file"; then specs+=("$file"); fi
done < <(find "$source_root" -path '*/api/*' -type f \( -name '*.yaml' -o -name '*.yml' -o -name '*.json' \) \
    -not -path '*/target/*' -not -path '*/build/*' | LC_ALL=C sort)
graphs=()
while IFS= read -r file; do graphs+=("$file"); done < <(find "$source_root" -path '*/api/*' -type f \
    -name '*.graphqls' -not -path '*/target/*' -not -path '*/build/*' | LC_ALL=C sort)
status=0
if [[ ${#specs[@]} -gt 0 ]]; then
    spectral="$(python3 "$repo_root/scripts/tools.py" path spectral)"
    "$spectral" lint --ruleset "$repo_root/config/spectral/ruleset.yaml" --fail-severity error \
        --format text --quiet "${specs[@]}" || status=1
fi

# Runs without current documents too: removing every contract is a breaking change.
python3 "$repo_root/scripts/api-compatibility.py" "$source_root" "$report_dir" ${specs[@]+"${specs[@]}"} \
    ${graphs[@]+"${graphs[@]}"} || {
    gate=$?
    if [[ $gate -gt $status ]]; then status=$gate; fi
}
exit "$status"
