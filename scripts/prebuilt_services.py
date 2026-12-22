"""Reuse of one service build across the pre-commit hook's slow checks (DEC-009).

scripts/verify-local.py builds a service once (its architecture build, which cleans, then its
test-quality build) and names the result in KBI_PREBUILT_SERVICES: a JSON file with the build's
start time and the service directories it built. The ArchUnit, integration evidence, test quality
and SonarQube checks then skip their own build for those services, and every report they read
must be newer than that start time. Without the variable, as in CI, each check builds itself.

The hook also records the exit code and reports of its PMD and ArchUnit checks in a results file
named by KBI_HOOK_RESULTS. The SonarQube check reuses them instead of running both again, when the
reports were written during this hook run.
"""
import json
import os
from pathlib import Path

ENV = "KBI_PREBUILT_SERVICES"
RESULTS_ENV = "KBI_HOOK_RESULTS"


def started(service):
    """The start time of the hook's build of this service, or None when the check must build."""
    stamp = os.environ.get(ENV)
    if not stamp:
        return None
    data = json.loads(Path(stamp).read_text(encoding="utf-8"))
    built = {Path(path).resolve() for path in data["services"]}
    return float(data["started"]) if Path(service).resolve() in built else None


def require_fresh(paths, since, label):
    """Fail unless every path exists and was written by the build that started at `since`."""
    stale = [str(path) for path in paths if not Path(path).is_file() or Path(path).stat().st_mtime < since - 1]
    if stale:
        raise ValueError(f"{label}: missing or older than the hook's build: {', '.join(stale)}")


def hook_result(name):
    """The exit code and reports of a check this hook run already ran, or None when it must run again."""
    path = os.environ.get(RESULTS_ENV)
    if not path:
        return None
    try:
        data = json.loads(Path(path).read_text(encoding="utf-8"))
        entry = data["checks"][name]
        status, reports, since = int(entry["exit"]), [Path(r) for r in entry["reports"]], float(data["started"])
    except (OSError, ValueError, KeyError, TypeError):
        return None
    if not reports or any(not r.is_file() or r.stat().st_mtime < since - 1 for r in reports):
        return None
    return status, reports
