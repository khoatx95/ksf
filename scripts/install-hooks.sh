#!/usr/bin/env bash
# Install the hooks of scripts/hooks for this clone (DEC-009): commit-msg checks Conventional
# Commits. No check runs before a commit or on push; GitHub Actions verifies every pushed branch.
# Usage: scripts/install-hooks.sh [--uninstall]
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
case "${1:-}" in
    "")
        chmod +x "$repo_root"/scripts/hooks/*
        git -C "$repo_root" config core.hooksPath scripts/hooks
        echo "Hooks installed: core.hooksPath=scripts/hooks (commit-msg)."
        ;;
    --uninstall)
        git -C "$repo_root" config --unset core.hooksPath || true
        echo "Hooks uninstalled: core.hooksPath unset."
        ;;
    *)
        echo "Usage: $0 [--uninstall]" >&2
        exit 2
        ;;
esac
