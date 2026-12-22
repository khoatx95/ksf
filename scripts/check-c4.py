#!/usr/bin/env python3
"""Check the C4 model (DEC-013 K8, STD-ARCH-08, STD-DOC-03).

1. Completeness: every application under services/ (a directory with a pom.xml) is a container of
   knowledge/architecture/c4/workspace.dsl whose identifier is the directory name.
2. Validity: the Structurizr CLI (config/tools/tools.json, a Docker image pinned by digest) parses
   the workspace: syntax, identifiers and every relationship's elements. The workspace is copied
   into the container; nothing from the host is mounted.

Whether the model is accurate stays a review question. Docker is required, as in CI.

Usage: python3 scripts/check-c4.py [repository-root]
Exit codes: 0 valid and complete, 1 invalid or incomplete, 2 Docker or the image is unavailable.
"""
import json
import os
from pathlib import Path
import re
import subprocess
import sys

WORKSPACE = Path("knowledge/architecture/c4/workspace.dsl")
COMMENTS = re.compile(r"/\*.*?\*/|^\s*(?://|#).*?$", re.S | re.M)


def containers(dsl):
    """Identifiers of the containers the workspace declares."""
    text = COMMENTS.sub("", dsl)
    return set(re.findall(r"^\s*([A-Za-z0-9_-]+)\s*=\s*container\b", text, re.M))


def services(root):
    """The applications under services/: directories with a Maven build."""
    folder = root / "services"
    return sorted(p.name for p in folder.iterdir() if (p / "pom.xml").is_file()) if folder.is_dir() else []


def missing(root, dsl):
    return [name for name in services(root) if name not in containers(dsl)]


def validate(root, image, run=subprocess.run):
    """Exit code and output of `validate` on the workspace, inside the image."""
    name = f"kbi-c4-{os.getpid()}"
    try:
        created = run(["docker", "create", "--name", name, "--network", "none", image,
                       "validate", "-w", "/tmp/workspace.dsl"], capture_output=True, text=True)
        if created.returncode != 0:
            return 2, created.stderr
        copied = run(["docker", "cp", str(root / WORKSPACE), f"{name}:/tmp/workspace.dsl"],
                     capture_output=True, text=True)
        if copied.returncode != 0:
            return 2, copied.stderr
        result = run(["docker", "start", "-a", name], capture_output=True, text=True)
        return (0 if result.returncode == 0 else 1), result.stdout + result.stderr
    finally:
        run(["docker", "rm", "-f", name], capture_output=True, text=True)


def main(argv):
    root = Path(argv[1]).resolve() if len(argv) > 1 else Path(__file__).resolve().parents[1]
    path = root / WORKSPACE
    if not path.is_file():
        print(f"C4 model missing: {WORKSPACE}")
        return 1
    absent = missing(root, path.read_text(encoding="utf-8"))
    for name in absent:
        print(f"C4 model: services/{name} is not a container of {WORKSPACE} (identifier {name})")
    tools = json.loads((Path(__file__).resolve().parents[1] / "config/tools/tools.json").read_text())
    status, output = validate(root, tools["structurizr"]["image"])
    if status != 0:
        print(output.strip() or "the Structurizr CLI could not run")
        print(f"C4 model invalid: {WORKSPACE}" if status == 1 else "C4 model check could not run (Docker?)")
        return status
    if absent:
        return 1
    print(f"C4 model valid: {WORKSPACE}; containers for {', '.join(services(root)) or 'no service yet'}.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
