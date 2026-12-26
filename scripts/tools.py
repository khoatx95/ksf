#!/usr/bin/env python3
"""Install pinned verification tools on first use and print how to run them.

    python3 scripts/tools.py path <tool>   # executable (binaries) or jar path (jars)
    python3 scripts/tools.py path semgrep  # Python tools, each in its own venv (tools/python/<tool>.txt)
    python3 scripts/tools.py path spectral # npm-installed Spectral CLI from tools/spectral
    python3 scripts/tools.py path asyncapi-diff  # Node script over npm-installed @asyncapi/diff

Artifacts come from config/tools/tools.json. Each download is verified against its
SHA-256 before it is unpacked; a mismatch aborts without installing anything.
Installs go to .cache/tools/ (ignored by Git) and are reused afterwards.
"""
import hashlib
import io
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
import venv
import zipfile

REPO = Path(__file__).resolve().parents[1]
MANIFEST = REPO / "config/tools/tools.json"
CACHE = REPO / ".cache/tools"


def platform_key():
    system = {"Linux": "linux", "Darwin": "darwin"}.get(platform.system())
    machine = {"x86_64": "x86_64", "AMD64": "x86_64", "arm64": "arm64", "aarch64": "arm64"}.get(platform.machine())
    if not system or not machine:
        sys.exit(f"Unsupported platform for pinned tools: {platform.system()} {platform.machine()}")
    return f"{system}-{machine}"


def download(url, expected_sha256):
    request = urllib.request.Request(url, headers={"User-Agent": "kbi-verification-tools"})
    with urllib.request.urlopen(request, timeout=300) as response:
        data = response.read()
    actual = hashlib.sha256(data).hexdigest()
    if actual != expected_sha256:
        sys.exit(f"Checksum mismatch for {url}: expected {expected_sha256}, got {actual}; refusing to install.")
    return data


def install_artifact(name):
    tools = json.loads(MANIFEST.read_text(encoding="utf-8"))
    if name not in tools or name.startswith("_"):
        sys.exit(f"Unknown tool: {name}. Known: {', '.join(k for k in tools if not k.startswith('_'))}")
    tool = tools[name]
    key = "any" if "any" in tool["artifacts"] else platform_key()
    artifact = tool["artifacts"].get(key)
    if artifact is None:
        sys.exit(f"No pinned {name} artifact for {key}")
    home = CACHE / f"{name}-{tool['version']}-{key}"
    # A jar keeps its file name; a binary is the archive member, or the download itself when it is
    # not an archive (no "member"), named after the tool.
    target = home / (Path(artifact["url"]).name if tool["type"] == "jar" else Path(artifact.get("member", name)).name)
    if target.exists():
        return target
    CACHE.mkdir(parents=True, exist_ok=True)
    staging = Path(tempfile.mkdtemp(prefix=f"{name}.", dir=CACHE))
    try:
        data = download(artifact["url"], artifact["sha256"])
        staged = staging / target.name
        if tool["type"] == "jar":
            staged.write_bytes(data)
        elif "member" not in artifact:
            staged.write_bytes(data)
            staged.chmod(0o755)
        else:
            staged.write_bytes(extract_member(data, artifact["url"], artifact["member"]))
            staged.chmod(0o755)
        staging.rename(home)
    finally:
        shutil.rmtree(staging, ignore_errors=True)
    return target


def extract_member(data, url, member):
    if url.endswith(".zip"):
        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            return archive.read(member)
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as archive:
        extracted = archive.extractfile(member)
        if extracted is None:
            sys.exit(f"{member} not found in {url}")
        return extracted.read()


def python_tool(name):
    """The tool's executable in its own venv, keyed by its requirements file's digest.
    One venv per tool, because the tools' dependency ranges conflict."""
    requirements = REPO / "tools/python" / f"{name}.txt"
    digest = hashlib.sha256(requirements.read_bytes()).hexdigest()[:12]
    home = CACHE / f"{name}-py-{digest}"
    marker = home / ".installed"
    if marker.exists():
        return home / "bin" / name
    # A venv is not relocatable, so it is built in place; the marker is written last,
    # and a failed or interrupted install is removed and rebuilt on the next run.
    shutil.rmtree(home, ignore_errors=True)
    try:
        venv.create(home, with_pip=True)
        subprocess.run([str(home / "bin/python"), "-m", "pip", "install", "--quiet",
                        "--disable-pip-version-check", "--requirement", str(requirements)],
                       check=True, stdout=sys.stderr)  # stdout carries only the tool path
        marker.write_text(digest, encoding="utf-8")
    except BaseException:
        shutil.rmtree(home, ignore_errors=True)
        raise
    return home / "bin" / name


# npm-installed tools: project directory and the path printed for callers.
NPM_TOOLS = {
    "spectral": ("tools/spectral", "node_modules/.bin/spectral"),
    "asyncapi-diff": ("tools/asyncapi-diff", "diff.cjs"),
    "graphql-diff": ("tools/graphql-diff", "diff.cjs"),
    "prd-validate": ("tools/prd", "validate.mjs"),
    "markdownlint-cli2": ("tools/prd", "node_modules/.bin/markdownlint-cli2"),
    "cspell": ("tools/prd", "node_modules/.bin/cspell"),
}


def npm_tool(name):
    directory, entry = NPM_TOOLS[name]
    project = REPO / directory
    if not (project / "node_modules/.package-lock.json").exists():
        if shutil.which("npm") is None:
            sys.exit(f"{name} needs Node.js 20+ and npm")
        # npm ci installs exactly the lockfile, verifying every package's integrity hash.
        subprocess.run(["npm", "ci", "--cache", str(CACHE / "npm"), "--no-audit", "--no-fund", "--loglevel=error"],
                       cwd=project, check=True, stdout=sys.stderr)  # stdout carries only the tool path
    return project / entry


def main(argv):
    if len(argv) != 3 or argv[1] != "path":
        sys.exit(__doc__)
    name = argv[2]
    if (REPO / "tools/python" / f"{name}.txt").exists():
        print(python_tool(name))
    elif name in NPM_TOOLS:
        print(npm_tool(name))
    else:
        print(install_artifact(name))


if __name__ == "__main__":
    main(sys.argv)
