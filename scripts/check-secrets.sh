#!/usr/bin/env bash
# Scan the Git history of a repository for committed secrets with the pinned Gitleaks.
# Usage: scripts/check-secrets.sh [--staged] [repository]   (default: this repository)
# --staged scans only the staged changes, for the pre-commit hook (DEC-009).
# Findings are redacted in the output and report. Any finding fails. See config/gitleaks/README.md.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
scope=()
if [[ "${1:-}" == "--staged" ]]; then
    scope=(--staged)
    shift
fi
if [[ $# -gt 1 ]]; then
    echo "Usage: $0 [--staged] [repository]" >&2
    exit 2
fi
target="$(cd "${1:-$repo_root}" && pwd)"
if ! git -C "$target" rev-parse --git-dir >/dev/null 2>&1; then
    echo "Not a Git repository: $target" >&2
    exit 2
fi
report="${SECRETS_REPORT_FILE:-$repo_root/build/reports/secrets/gitleaks.json}"
mkdir -p "$(dirname "$report")"
gitleaks="$(python3 "$repo_root/scripts/tools.py" path gitleaks)"

# History (or the staged changes), not the working tree: untracked local files (e.g. a developer's
# gitignored credentials) are not part of the repository.
status=0
"$gitleaks" git "${scope[@]+"${scope[@]}"}" "$target" \
    --config "$repo_root/config/gitleaks/gitleaks.toml" \
    --gitleaks-ignore-path "$repo_root/config/gitleaks/.gitleaksignore" \
    --redact --no-banner --exit-code 1 \
    --report-format json --report-path "$report" || status=$?
echo "Secrets report: $report"
exit "$status"
