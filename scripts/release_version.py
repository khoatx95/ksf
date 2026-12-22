#!/usr/bin/env python3
"""The next release version of a service, from its Conventional Commits (DEC-013 K23 Q3).

Rules (config/commits/README.md):
- Each service has its own Semantic Version; releases are tagged `<service>-v<version>`.
- Only commits that change services/<service>/ count, since the last release tag.
- `!` after the type or a `BREAKING CHANGE:` footer raises the major version, `feat` the minor
  version, `fix` and `perf` the patch version; other types release nothing. The highest wins.
- The first release takes the version of the service's pom.xml (without -SNAPSHOT).

Usage: release_version.py <service>
Prints the next version, or nothing when no commit since the last release is releasable.
"""
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

REPO = Path(__file__).resolve().parents[1]
SUBJECT = re.compile(r"^(?P<type>[a-z]+)(\([^)]*\))?(?P<breaking>!)?: ")
BREAKING = re.compile(r"^BREAKING[ -]CHANGE: ", re.M)
ORDER = {"patch": 1, "minor": 2, "major": 3}
VERSION = re.compile(r"^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$")


def bump(subject, body=""):
    """The version part a commit raises, or None."""
    match = SUBJECT.match(subject)
    if not match:
        return None
    if match["breaking"] or BREAKING.search(body):
        return "major"
    return {"feat": "minor", "fix": "patch", "perf": "patch"}.get(match["type"])


def raise_version(version, part):
    major, minor, patch = (int(n) for n in VERSION.fullmatch(version).groups())
    if part == "major":
        return f"{major + 1}.0.0"
    if part == "minor":
        return f"{major}.{minor + 1}.0"
    return f"{major}.{minor}.{patch + 1}"


def next_version(previous, first, commits):
    """previous: the last released version or None; first: the version of a first release;
    commits: (subject, body) pairs since the last release. None when nothing is released."""
    if previous is None:
        return first if commits else None
    parts = [part for subject, body in commits if (part := bump(subject, body))]
    return raise_version(previous, max(parts, key=ORDER.get)) if parts else None


def git(*args, repo=REPO):
    return subprocess.run(["git", "-C", str(repo), *args], text=True, capture_output=True, check=True).stdout


def last_release(service, repo=REPO):
    """The highest `<service>-v<version>` tag and its version, or (None, None)."""
    prefix = f"{service}-v"
    versions = [tag[len(prefix):] for tag in git("tag", "--list", f"{prefix}*", repo=repo).split()
                if VERSION.fullmatch(tag[len(prefix):])]
    if not versions:
        return None, None
    version = max(versions, key=lambda v: tuple(int(n) for n in v.split(".")))
    return prefix + version, version


def commits_since(service, tag, repo=REPO):
    log = git("log", "--format=%s%x1f%b%x1e", f"{tag}..HEAD" if tag else "HEAD", "--", f"services/{service}",
              repo=repo)
    return [tuple((entry.strip("\n").split("\x1f", 1) + [""])[:2]) for entry in log.split("\x1e") if entry.strip()]


def pom_version(service, repo=REPO):
    pom = ET.parse(repo / "services" / service / "pom.xml").getroot()
    version = pom.findtext("{http://maven.apache.org/POM/4.0.0}version", default="")
    version = version.removesuffix("-SNAPSHOT")
    if not VERSION.fullmatch(version):
        raise ValueError(f"services/{service}/pom.xml: version {version!r} is not MAJOR.MINOR.PATCH")
    return version


def main(argv):
    if len(argv) != 1:
        print(__doc__, file=sys.stderr)
        return 2
    service = argv[0]
    tag, previous = last_release(service)
    version = next_version(previous, pom_version(service), commits_since(service, tag))
    if version:
        print(version)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
