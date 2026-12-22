#!/usr/bin/env bash
# Run the pinned Semgrep image (config/tools/tools.json) on a copy of the files it needs.
# Usage: scripts/semgrep.sh [--mount DIR]... -- <semgrep arguments>
#
# The rules (config/semgrep), .semgrepignore and every --mount directory are streamed into the
# container as a tar archive and extracted at their absolute host paths, so reported paths match
# the host. Build output (target, build, node_modules, .git) is left out. Nothing from the host is
# mounted: on Docker Desktop for macOS, every container with a host directory mount left the
# Docker backend permanently busier, about 10% CPU per container, until Docker restarted. No
# network: rules are local and metrics are disabled.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
image="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["semgrep"]["image"])' \
    "$repo_root/config/tools/tools.json")"
if ! command -v docker >/dev/null 2>&1; then
    echo "Semgrep runs in Docker ($image); install and start Docker." >&2
    exit 2
fi
paths=("$repo_root/config/semgrep")
[[ -f "$repo_root/.semgrepignore" ]] && paths+=("$repo_root/.semgrepignore")
while [[ $# -gt 0 && "$1" != "--" ]]; do
    if [[ "$1" == "--mount" && $# -ge 2 ]]; then
        paths+=("$(cd "$2" && pwd)")
        shift 2
    else
        echo "Usage: $0 [--mount DIR]... -- <semgrep arguments>" >&2
        exit 2
    fi
done
[[ "${1:-}" == "--" ]] && shift
relative=()
for path in "${paths[@]}"; do
    relative+=("${path#/}")
done

# Root inside the container only recreates the host paths; the container has no mounts and no network.
tar -C / -cf - --exclude target --exclude build --exclude node_modules --exclude .git "${relative[@]}" |
    docker run --rm -i --network none -e HOME=/tmp \
        -e SEMGREP_SEND_METRICS=off -e SEMGREP_ENABLE_VERSION_CHECK=0 \
        --entrypoint sh "$image" -c 'tar -x -C / && mkdir -p "$1" && cd "$1" && shift && exec semgrep "$@"' \
        semgrep "$PWD" "$@"
