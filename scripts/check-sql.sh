#!/usr/bin/env bash
# Check service migrations (src/main/resources/db/migration/*.sql) under services/ (DEC-013 K11 Q8, Q9):
#   1. SQLFluff 4.5.0 lint with config/sql/.sqlfluff (PostgreSQL dialect, lowercase);
#   2. scripts/sql-conventions.py: snake_case names, constraint and index prefixes, audit columns,
#      a COMMENT ON for every table and column (the data dictionary), expand-only migrations from
#      config/sql/expand-only.json on, and migrations unchanged since the service's newest release tag.
# Any finding fails. See config/sql/README.md.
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

migrations=()  # bash 3.2 (macOS) has no mapfile
while IFS= read -r migration; do migrations+=("$migration"); done \
    < <(find "$source_root" -type d \( -name target -o -name build -o -name .git \) -prune -o \
        -type f -path '*/src/main/resources/db/migration/*.sql' -print | LC_ALL=C sort)
if [[ ${#migrations[@]} -eq 0 ]]; then
    echo "SKIP: No SQL migrations under $source_root."
    exit 0
fi

status=0
sqlfluff="$(python3 "$repo_root/scripts/tools.py" path sqlfluff)"
"$sqlfluff" lint --config "$repo_root/config/sql/.sqlfluff" --nocolor "${migrations[@]}" || status=1
python3 "$repo_root/scripts/sql-conventions.py" "$source_root" || status=1
exit "$status"
