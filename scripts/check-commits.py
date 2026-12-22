#!/usr/bin/env python3
"""Check commit subject lines against Conventional Commits 1.0.0 (config/commits, DEC-004 Q4).

Merge commits and commits reachable from the configured baseline (history before the decision)
are skipped.

Usage:
    python3 scripts/check-commits.py [--repo DIR] RANGE
    python3 scripts/check-commits.py [--repo DIR] --push BEFORE AFTER --base REF
    python3 scripts/check-commits.py [--repo DIR] --message FILE

--message checks one commit message file, as the commit-msg hook passes it (DEC-009): comment
lines and everything below the scissors line are ignored, the subject is the first remaining
line, and a merge in progress is skipped. `fixup!`, `squash!` and `amend!` subjects pass, since
they are folded into a conforming commit before pushing; the range check still rejects them.

The configuration is read from DIR (default: this repository). With --push, the range is BEFORE..AFTER; when BEFORE is all zeros (a new branch) or not present
(after a force push), it is REF..AFTER. Exit 0: all conform; 1: a subject does not conform;
2: usage or Git error.
"""
import json
from pathlib import Path
import re
import subprocess
import sys

REPO = Path(__file__).resolve().parents[1]


def git(repo, *args, check=True):
    result = subprocess.run(["git", "-C", str(repo), *args], text=True, capture_output=True)
    if check and result.returncode != 0:
        raise RuntimeError(f"git {' '.join(args)}: {result.stderr.strip()}")
    return result


def pattern(types):
    return re.compile(rf"^(?:{'|'.join(map(re.escape, types))})(?:\([^()\r\n]+\))?!?: \S.*$")


def commits(repo, revision_range, baseline):
    exclude = []
    if baseline:
        if git(repo, "cat-file", "-e", f"{baseline}^{{commit}}", check=False).returncode != 0:
            raise RuntimeError(f"baseline commit {baseline} is not in the repository; fetch the full history")
        exclude = [f"^{baseline}"]
    output = git(repo, "log", "--no-merges", "--format=%H%x00%s", revision_range, *exclude, "--").stdout
    return [line.split("\0", 1) for line in output.splitlines() if line]


def push_range(repo, before, after, base):
    exists = git(repo, "cat-file", "-e", f"{before}^{{commit}}", check=False).returncode == 0
    if re.fullmatch(r"0+", before) or not exists:
        return f"{base}..{after}"
    return f"{before}..{after}"


AUTOSQUASH = re.compile(r"^(?:fixup|squash|amend)! ")
SCISSORS = "# ------------------------ >8 ------------------------"


def message_subject(path):
    lines = []
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if line.startswith(SCISSORS):
            break
        if not line.startswith("#"):
            lines.append(line.strip())
    return next((line for line in lines if line), "")


def check_message(repo, path, regex, types):
    if git(repo, "rev-parse", "-q", "--verify", "MERGE_HEAD", check=False).returncode == 0:
        print("Merge in progress; the message is not checked.")
        return 0
    subject = message_subject(path)
    if regex.match(subject) or AUTOSQUASH.match(subject):
        print(f"Commit message conforms: {subject!r}")
        return 0
    print(f"NONCONFORMING commit message {subject!r}: expected 'type(scope)!: description' with type "
          f"{', '.join(types)} (config/commits/README.md)")
    return 1


def main(argv):
    args = argv[1:]
    repo = REPO
    if args[:1] == ["--repo"] and len(args) >= 2:
        repo, args = Path(args[1]), args[2:]
    config = json.loads((repo / "config/commits/conventional-commits.json").read_text(encoding="utf-8"))
    if len(args) == 2 and args[0] == "--message":
        return check_message(repo, args[1], pattern(config["types"]), config["types"])
    try:
        if len(args) == 1 and not args[0].startswith("-"):
            revision_range = args[0]
        elif len(args) == 5 and args[0] == "--push" and args[3] == "--base":
            revision_range = push_range(repo, args[1], args[2], args[4])
        else:
            print(__doc__, file=sys.stderr)
            return 2
        found = commits(repo, revision_range, config.get("baseline"))
    except RuntimeError as error:
        print(f"ERROR: {error}")
        return 2
    regex = pattern(config["types"])
    bad = [(sha, subject) for sha, subject in found if not regex.match(subject)]
    for sha, subject in bad:
        print(f"NONCONFORMING {sha[:12]} {subject!r}: expected 'type(scope)!: description' with type "
              f"{', '.join(config['types'])} (config/commits/README.md)")
    print(f"Checked {len(found)} commit(s) in {revision_range}; {len(bad)} nonconforming.")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
