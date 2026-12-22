#!/usr/bin/env python3
"""Verify scripts/check-commits.py in a temporary Git repository: conforming subjects pass;
nonconforming ones fail; merge commits and commits up to the baseline are skipped; push ranges
fall back to the base branch for a new branch or a missing BEFORE commit; a missing baseline is an
error; a commit message file (commit-msg hook, DEC-009) is checked by its subject, ignoring comments
and the scissors section, allowing autosquash subjects and skipping a merge in progress."""
import json
from pathlib import Path
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
ZERO = "0" * 40


def git(repo, *args):
    return subprocess.run(["git", "-C", str(repo), *args], text=True, capture_output=True, check=True).stdout.strip()


def commit(repo, subject):
    git(repo, "commit", "--allow-empty", "-q", "-m", subject)
    return git(repo, "rev-parse", "HEAD")


def check(repo, *args, status, expected=()):
    result = subprocess.run(["python3", str(REPO / "scripts/check-commits.py"), "--repo", str(repo), *args],
                            text=True, capture_output=True)
    output = result.stdout + result.stderr
    if result.returncode != status or any(text not in output for text in expected):
        raise AssertionError(f"{args}: expected {status} with {expected}, got {result.returncode}:\n{output}")
    return output


with tempfile.TemporaryDirectory(prefix="kbi commits ") as temporary:
    repo = Path(temporary)
    git(repo, "init", "-q", "-b", "main")
    git(repo, "config", "user.email", "test@example.invalid")
    git(repo, "config", "user.name", "Test")
    git(repo, "config", "commit.gpgsign", "false")
    config = json.loads((REPO / "config/commits/conventional-commits.json").read_text())
    (repo / "config/commits").mkdir(parents=True)

    def configure(baseline):
        (repo / "config/commits/conventional-commits.json").write_text(json.dumps({**config, "baseline": baseline}))

    legacy = commit(repo, "Initial commit without a type")
    configure(legacy)
    main = commit(repo, "chore: start the convention")
    git(repo, "checkout", "-q", "-b", "feature")
    good = [commit(repo, s) for s in ("feat: add orders", "fix(api): reject empty names",
                                      "feat(api)!: drop the v1 endpoint", "docs: explain retries",
                                      "revert: feat: add orders")]
    check(repo, f"{main}..HEAD", status=0, expected=("Checked 5 commit(s)", "0 nonconforming"))
    check(repo, f"{legacy}~0..HEAD", status=0, expected=("Checked 6 commit(s)",))  # the baseline itself is skipped

    for subject in ("Add orders", "feat:add orders", "feature: add orders", "feat(): add orders", "fix: ",
                    "WIP", "fixup! feat: add orders"):
        commit(repo, subject)
        check(repo, f"{good[-1]}..HEAD", status=1, expected=("NONCONFORMING", "1 nonconforming"))
        git(repo, "reset", "-q", "--hard", good[-1])

    # Merge commits are skipped; the merged commits themselves are checked.
    git(repo, "checkout", "-q", "-b", "side", main)
    side = commit(repo, "test: cover the side branch")
    git(repo, "checkout", "-q", "feature")
    git(repo, "merge", "-q", "--no-ff", "-m", "Merge branch 'side' into feature", "side")
    check(repo, f"{good[-1]}..HEAD", status=0, expected=("Checked 1 commit(s)",))

    # Push ranges: an existing BEFORE, a new branch (zeros) and a missing BEFORE (force push).
    head = git(repo, "rev-parse", "HEAD")
    check(repo, "--push", good[0], head, "--base", "main", status=0, expected=(f"{good[0]}..{head}",))
    check(repo, "--push", ZERO, head, "--base", "main", status=0, expected=(f"main..{head}", "Checked 6 commit(s)"))
    check(repo, "--push", "1" * 40, head, "--base", "main", status=0, expected=(f"main..{head}",))

    configure("2" * 40)
    check(repo, f"{main}..HEAD", status=2, expected=("is not in the repository",))
    check(repo, status=2)

    # Commit message files, as the commit-msg hook receives them.
    message = repo / "COMMIT_EDITMSG"
    for text, status in (("# Please enter the commit message\n\nfeat(api): add orders\n\nBody.\n", 0),
                         ("fixup! feat: add orders\n", 0),
                         ("Add orders\n# feat: add orders\n", 1),
                         ("# feat: only a comment\n", 1),
                         ("# ------------------------ >8 ------------------------\nfeat: below the scissors\n", 1)):
        message.write_text(text)
        check(repo, "--message", str(message), status=status,
              expected=("conforms",) if status == 0 else ("NONCONFORMING commit message",))
    git(repo, "checkout", "-q", "-b", "other", main)
    commit(repo, "test: diverge")
    subprocess.run(["git", "-C", str(repo), "merge", "--no-ff", "--no-commit", "-q", "feature"], capture_output=True)
    message.write_text("Merge branch 'feature' into other\n")
    check(repo, "--message", str(message), status=0, expected=("Merge in progress",))
    git(repo, "merge", "--abort")

print("Commit message checks passed: conforming types, scopes and breaking marks, nonconforming subjects, merge "
      "commits and baseline history skipped, push ranges for existing, new and force-pushed branches, a "
      "missing baseline, and commit message files from the commit-msg hook.")
