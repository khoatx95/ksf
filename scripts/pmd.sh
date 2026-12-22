#!/usr/bin/env bash
# Download the pinned official distribution once, then pass arguments to PMD.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
pmd_version=7.30.0
pmd_sha256=14fbf34dbcb51e895e27c33898cd6d7e9d028b1cc22ae23a5e8b100f7538446e
cache_dir="$repo_root/.cache/pmd"
pmd_home="$cache_dir/pmd-bin-$pmd_version"

if [[ ! -x "$pmd_home/bin/pmd" ]]; then
    mkdir -p "$cache_dir"
    download_dir="$(mktemp -d "$cache_dir/download.XXXXXX")"
    trap 'rm -rf "$download_dir"' EXIT
    archive="$download_dir/pmd.zip"
    curl --fail --location --silent --show-error --retry 2 \
        "https://github.com/pmd/pmd/releases/download/pmd_releases/$pmd_version/pmd-dist-$pmd_version-bin.zip" \
        --output "$archive"
    if command -v sha256sum >/dev/null 2>&1; then
        actual_sha256="$(sha256sum "$archive" | cut -d ' ' -f 1)"
    else
        actual_sha256="$(shasum -a 256 "$archive" | cut -d ' ' -f 1)"
    fi
    if [[ "$actual_sha256" != "$pmd_sha256" ]]; then
        echo "PMD archive checksum mismatch; refusing to install." >&2
        exit 1
    fi
    unzip -q "$archive" -d "$download_dir"
    mv "$download_dir/pmd-bin-$pmd_version" "$pmd_home"
    rm -rf "$download_dir"
    trap - EXIT
fi

exec "$pmd_home/bin/pmd" "$@"
