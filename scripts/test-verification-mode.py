#!/usr/bin/env python3
"""Verify scripts/verification_mode.py (DEC-012): the mode switch, results under each mode, the CI
wrapper's exit codes in block and warning mode, and that nothing is written to the repository."""
import importlib.util
import io
import os
from pathlib import Path
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("verification_mode", REPO / "scripts/verification_mode.py")
verification = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verification)
os.environ.pop("KBI_VERIFICATION_MODE", None)


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


def files(repo):
    return sorted(str(p.relative_to(repo)) for p in repo.rglob("*") if p.is_file() and ".git" not in p.parts)


with tempfile.TemporaryDirectory() as directory:
    repo = Path(directory)
    subprocess.run(["git", "init", "-q", str(repo)], check=True)

    # The mode: block without a file, the file's mode, an error for an invalid one, the override.
    expect(verification.mode(repo) == "block", "no mode file blocks")
    (repo / verification.MODE_FILE).parent.mkdir(parents=True)
    (repo / verification.MODE_FILE).write_text('{"mode": "warn"}')
    expect(verification.mode(repo) == "warn", "the file's mode")
    for invalid in ('{"mode": "off"}', "not json"):
        (repo / verification.MODE_FILE).write_text(invalid)
        try:
            verification.mode(repo)
            raise AssertionError(f"accepted {invalid}")
        except verification.ModeError:
            pass
    (repo / verification.MODE_FILE).write_text('{"mode": "warn"}')
    os.environ["KBI_VERIFICATION_MODE"] = "block"
    expect(verification.mode(repo) == "block", "the override wins")
    del os.environ["KBI_VERIFICATION_MODE"]

    # Results: passed, a warning in warning mode, a failure in block mode.
    expect(verification.outcome(0, repo=repo) == "passed", "passed")
    expect(verification.outcome(3, repo=repo) == "warning", "warning")
    expect(verification.outcome(3, repo=repo, current_mode="block") == "failed", "failed")

    # The CI wrapper: the command's exit code in block mode, 0 and an annotation in warning mode.
    failing = [sys.executable, "-c", "print('finding'); raise SystemExit(4)"]
    out = io.StringIO()
    expect(verification.run_command("wrapped", failing, repo=repo, out=out) == 0, "warning mode passes")
    expect("finding" in out.getvalue() and "::warning title=wrapped::" in out.getvalue(), out.getvalue())
    (repo / verification.MODE_FILE).write_text('{"mode": "block"}')
    expect(verification.run_command("wrapped", failing, repo=repo, out=io.StringIO()) == 4, "block mode fails")
    expect(files(repo) == ["config/verification/mode.json"], f"nothing else is written: {files(repo)}")

    # The command line: usage errors, record and the mode subcommand.
    script = str(REPO / "scripts/verification_mode.py")
    usage = subprocess.run([sys.executable, script, "run", "--name"], capture_output=True, text=True)
    expect(usage.returncode == 2, usage.stdout)
    recorded = subprocess.run([sys.executable, script, "record", "--name", "step", "--exit", "0"],
                              capture_output=True, text=True)
    expect(recorded.returncode == 0 and recorded.stdout.strip() == "passed", recorded.stdout)
    shown = subprocess.run([sys.executable, script, "mode"], capture_output=True, text=True)
    expect(shown.returncode == 0 and shown.stdout.strip() in verification.MODES, shown.stdout)

print("Verification mode checks passed: the mode switch and its override, results under each mode, the CI "
      "wrapper's exit codes in block and warning mode, and no history written (DEC-012).")
