#!/usr/bin/env bash
# Install the verification hooks of scripts/hooks for this clone (DEC-009): pre-commit runs every
# check the staged paths select, commit-msg checks Conventional Commits. Nothing runs on push.
# Usage: scripts/install-hooks.sh [--uninstall]
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
case "${1:-}" in
    "")
        chmod +x "$repo_root"/scripts/hooks/*
        git -C "$repo_root" config core.hooksPath scripts/hooks
        echo "Hooks installed: core.hooksPath=scripts/hooks (pre-commit, commit-msg)."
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
