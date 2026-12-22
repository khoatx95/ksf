#!/usr/bin/env python3
"""Verify scripts/check-secrets.sh against temporary Git repositories.

The fake token is generated at run time, so no secret-shaped literal exists in this
repository's own history for the real scan to flag.
"""
import os
from pathlib import Path
import secrets
import string
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
GIT = ["git", "-c", "user.name=test", "-c", "user.email=test@example.com", "-c", "commit.gpgsign=false"]


def git(repo, *args):
    subprocess.run([*GIT, *args], cwd=repo, check=True, capture_output=True)


def scan(repo, report, *options):
    return subprocess.run([str(REPO / "scripts/check-secrets.sh"), *options, str(repo)], text=True, capture_output=True,
                          env={**os.environ, "SECRETS_REPORT_FILE": str(report)})


with tempfile.TemporaryDirectory(prefix="kbi secrets ") as temporary:
    base = Path(temporary)
    report = base / "gitleaks.json"
    repo = base / "repo"
    repo.mkdir()
    git(repo, "init", "--quiet")
    (repo / "App.java").write_text("class App { String token = System.getenv(\"API_TOKEN\"); }\n")
    git(repo, "add", ".")
    git(repo, "commit", "--quiet", "-m", "clean")
    result = scan(repo, report)
    if result.returncode != 0:
        raise AssertionError(f"A clean history must pass\n{result.stdout}{result.stderr}")

    token = "ghp_" + "".join(secrets.choice(string.ascii_letters + string.digits) for _ in range(36))
    (repo / "config.yaml").write_text(f"github:\n  token: {token}\n")
    git(repo, "add", ".")
    git(repo, "commit", "--quiet", "-m", "leak")
    (repo / "config.yaml").unlink()
    git(repo, "commit", "--quiet", "-am", "remove the file again")
    result = scan(repo, report)
    output = result.stdout + result.stderr + report.read_text()
    if result.returncode != 1:
        raise AssertionError(f"A secret anywhere in history must fail\n{result.stdout}{result.stderr}")
    if "github-pat" not in output:
        raise AssertionError(f"Expected the github-pat rule:\n{output}")
    if token in output:
        raise AssertionError("Findings must be redacted in output and report")

    # --staged (pre-commit hook, DEC-009): only staged content counts, not history or unstaged files.
    staged = base / "staged"
    staged.mkdir()
    git(staged, "init", "--quiet")
    (staged / "App.java").write_text("class App {}\n")
    git(staged, "add", ".")
    git(staged, "commit", "--quiet", "-m", "clean")
    (staged / "local.yaml").write_text(f"github:\n  token: {token}\n")
    result = scan(staged, report, "--staged")
    if result.returncode != 0:
        raise AssertionError(f"An unstaged file must not fail the staged scan\n{result.stdout}{result.stderr}")
    git(staged, "add", "local.yaml")
    result = scan(staged, report, "--staged")
    if result.returncode != 1 or token in result.stdout + result.stderr + report.read_text():
        raise AssertionError(f"A staged secret must fail, redacted\n{result.stdout}{result.stderr}")

print("Secrets checks passed: clean history, a secret deleted after commit still detected, redaction, and "
      "the staged scan for the pre-commit hook.")
