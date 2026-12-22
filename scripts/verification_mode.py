#!/usr/bin/env python3
"""The verification mode (DEC-012).

`config/verification/mode.json` says whether the runners (the Git hooks through
scripts/verify-local.py, the CI workflows through this script, and scripts/deliver-local.py) block
on a failed check (`"block"`) or report it as a warning and go on (`"warn"`). Without the file,
they block. The check scripts themselves are unchanged: they exit non-zero on a finding. No
history of results is kept.

Self-tests set the mode with KBI_VERIFICATION_MODE.

Usage (CI steps):
    python3 scripts/verification_mode.py run --name NAME -- COMMAND...
    python3 scripts/verification_mode.py record --name NAME --exit CODE
    python3 scripts/verification_mode.py mode

`run` runs COMMAND, streams its output and exits with its exit code in block mode, or 0 in warn
mode (with a GitHub Actions warning annotation for a failure). `record` prints the result of a step
that ran otherwise, such as a GitHub Action. `mode` prints the mode.
"""
import json
import os
from pathlib import Path
import re
import subprocess
import sys

REPO = Path(__file__).resolve().parents[1]
MODE_FILE = Path("config/verification/mode.json")  # relative to the repository
MODES = ("block", "warn")


class ModeError(Exception):
    pass


def mode(repo=REPO):
    """The configured mode; `block` without a mode file. An invalid file is an error, not a mode."""
    override = os.environ.get("KBI_VERIFICATION_MODE")
    if override:
        if override not in MODES:
            raise ModeError(f"KBI_VERIFICATION_MODE must be one of {', '.join(MODES)}, not {override!r}")
        return override
    path = repo / MODE_FILE
    if not path.is_file():
        return "block"
    try:
        value = json.loads(path.read_text(encoding="utf-8")).get("mode")
    except (OSError, ValueError, AttributeError) as error:
        raise ModeError(f"{MODE_FILE} is not valid JSON: {error}") from error
    if value not in MODES:
        raise ModeError(f"{MODE_FILE}: mode must be one of {', '.join(MODES)}, not {value!r}")
    return value


def result(exit_code, current_mode):
    """A check's result: `passed`, `warning` in warn mode, or `failed`."""
    return "passed" if exit_code == 0 else ("warning" if current_mode == "warn" else "failed")


def outcome(exit_code, repo=REPO, current_mode=None):
    """The result of one check under the current mode; nothing is written."""
    return result(exit_code, current_mode or mode(repo))


def run_command(name, command, repo=REPO, out=sys.stdout):
    """Run a check and stream its output; return the exit code the runner should use."""
    current = mode(repo)
    process = subprocess.Popen(command, cwd=repo, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    for line in process.stdout:
        out.write(line)
    status = process.wait()
    if result(status, current) == "warning":
        out.write(f"::warning title={name}::failed with exit {status} (DEC-012 warning mode)\n")
        return 0
    return status


def main(argv):
    args = argv[1:]
    try:
        if args == ["mode"]:
            print(mode())
            return 0
        if len(args) == 5 and args[0] == "record" and args[1] == "--name" and args[3] == "--exit" \
                and re.fullmatch(r"-?\d+", args[4]):
            print(outcome(int(args[4])))
            return 0
    except ModeError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 2
    if len(args) >= 4 and args[0] == "run" and args[1] == "--name" and "--" in args:
        separator = args.index("--")
        command = args[separator + 1:]
        if separator == 3 and command:
            try:
                return run_command(args[2], command)
            except ModeError as error:
                print(f"ERROR: {error}", file=sys.stderr)
                return 2
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
