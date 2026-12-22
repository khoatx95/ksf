#!/usr/bin/env python3
"""Release notes and changelogs of a service, from its Conventional Commits (DEC-013 K27 Q1).

- Release notes: the commits that change services/<service>/ since the previous release, grouped
  as Breaking changes, Features and Fixes (Keep a Changelog). Other commit types do not appear.
  Local delivery writes them into the annotated release tag `<service>-v<version>`.
- Changelog: every release of the service, newest first, with its notes.
- Version consistency (STD-DOC-08): each release's version is the one its commits give from the
  previous release (scripts/release_version.py); the first release is not checked.

Usage: changelog.py <service>            print the changelog
       changelog.py --notes <service>    print the notes of the next release (from HEAD)
       changelog.py --check <service>    check the version of every release
"""
import re
import sys

import release_version as rv

SUBJECT = re.compile(r"^(?P<type>[a-z]+)(\((?P<scope>[^)]*)\))?(?P<breaking>!)?: (?P<text>.+)$")
SECTIONS = (("Breaking changes", "major"), ("Features", "minor"), ("Fixes", "patch"))


def notes(commits):
    """Markdown release notes of (subject, body) commits, or "" when none is releasable."""
    grouped = {title: [] for title, _ in SECTIONS}
    for subject, body in commits:
        part = rv.bump(subject, body)
        match = SUBJECT.match(subject)
        if not part or not match:
            continue
        title = next(title for title, kind in SECTIONS if kind == part)
        scope = f"**{match['scope']}:** " if match["scope"] else ""
        grouped[title].append(f"- {scope}{match['text']}")
    blocks = [f"### {title}\n\n" + "\n".join(entries) for title, entries in grouped.items() if entries]
    return "\n\n".join(blocks)


def releases(service, repo=rv.REPO):
    """(tag, version) of every release of the service, oldest first."""
    prefix = f"{service}-v"
    versions = [tag[len(prefix):] for tag in rv.git("tag", "--list", f"{prefix}*", repo=repo).split()
                if rv.VERSION.fullmatch(tag[len(prefix):])]
    return [(prefix + v, v) for v in sorted(versions, key=lambda v: tuple(int(n) for n in v.split(".")))]


def commits_between(service, older, newer, repo=rv.REPO):
    span = f"{older}..{newer}" if older else newer
    log = rv.git("log", "--format=%s%x1f%b%x1e", span, "--", f"services/{service}", repo=repo)
    return [tuple((entry.strip("\n").split("\x1f", 1) + [""])[:2]) for entry in log.split("\x1e") if entry.strip()]


def changelog(service, repo=rv.REPO):
    entries, previous = [], None
    for tag, version in releases(service, repo):
        date = rv.git("log", "-1", "--format=%cs", tag, repo=repo).strip()
        body = notes(commits_between(service, previous, tag, repo)) or "No releasable changes."
        entries.append(f"## {version} ({date})\n\n{body}")
        previous = tag
    return f"# Changelog of {service}\n\n" + ("\n\n".join(reversed(entries)) if entries else "No releases yet.")


def inconsistent(service, repo=rv.REPO):
    """Releases whose version is not the one their commits give."""
    problems, previous = [], None
    for tag, version in releases(service, repo):
        if previous:
            expected = rv.next_version(previous[1], version, commits_between(service, previous[0], tag, repo))
            if expected != version:
                problems.append(f"{tag}: the commits since {previous[0]} give {expected or 'no release'}")
        previous = (tag, version)
    return problems


def main(argv):
    if len(argv) == 1 and not argv[0].startswith("-"):
        print(changelog(argv[0]))
        return 0
    if len(argv) == 2 and argv[0] == "--notes":
        tag, _ = rv.last_release(argv[1])
        print(notes(commits_between(argv[1], tag, "HEAD")))
        return 0
    if len(argv) == 2 and argv[0] == "--check":
        problems = inconsistent(argv[1])
        for problem in problems:
            print(problem)
        print("Release versions are consistent." if not problems else f"{len(problems)} inconsistent release(s).")
        return 1 if problems else 0
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
