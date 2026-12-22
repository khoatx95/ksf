#!/usr/bin/env python3
"""Verify scripts/check-test-quality.py with temporary services and sample JaCoCo/PIT reports."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time

REPO = Path(__file__).resolve().parents[1]
JACOCO = """<?xml version="1.0" encoding="UTF-8"?>
<report name="app">
  <package name="com/example"><counter type="LINE" missed="99" covered="1"/></package>
  <counter type="INSTRUCTION" missed="10" covered="90"/>
  <counter type="LINE" missed="25" covered="75"/>
  <counter type="BRANCH" missed="10" covered="30"/>
</report>
"""
PIT = """<?xml version="1.0" encoding="UTF-8"?>
<mutations>
  <mutation detected="true" status="KILLED"/>
  <mutation detected="true" status="TIMED_OUT"/>
  <mutation detected="false" status="SURVIVED"/>
  <mutation detected="false" status="NO_COVERAGE"/>
</mutations>
"""


def service(root, name, config, reports=True):
    home = root / name
    (home / "target/site/jacoco").mkdir(parents=True)
    (home / "target/pit-reports").mkdir(parents=True)
    if reports:
        (home / "target/site/jacoco/jacoco.xml").write_text(JACOCO)
        (home / "target/pit-reports/mutations.xml").write_text(PIT)
    (home / "test-quality.json").write_text(json.dumps({
        "jacocoReports": ["target/site/jacoco/jacoco.xml"],
        "pitReports": ["target/pit-reports/mutations.xml"], **config}))


def check(root, expected_status, expected=()):
    result = subprocess.run(["python3", str(REPO / "scripts/check-test-quality.py"), str(root)],
                            text=True, capture_output=True)
    if result.returncode != expected_status:
        raise AssertionError(f"Expected {expected_status}, got {result.returncode}\n{result.stdout}{result.stderr}")
    for text in expected:
        if text not in result.stdout:
            raise AssertionError(f"Missing '{text}' in:\n{result.stdout}")


with tempfile.TemporaryDirectory(prefix="kbi test quality ") as temporary:
    base = Path(temporary)
    empty = base / "empty"
    empty.mkdir()
    check(empty, 0, ("SKIP:",))

    # Report-only by default (DEC-001): low numbers are shown, not failed.
    reported = base / "reported"
    service(reported, "app", {})
    check(reported, 0, ("lineCoverage: 75.0% [report only]", "branchCoverage: 75.0% [report only]",
                        "mutationScore: 50.0% [report only]"))

    missing = base / "missing"
    service(missing, "app", {}, reports=False)
    check(missing, 2, ("missing reports (no evidence)",))

    # The pre-commit hook's shared build (DEC-009): the check skips its build, but only fresh reports count.
    prebuilt = base / "prebuilt"
    service(prebuilt, "app", {"buildCommand": ["false"]})
    for offset, status, text in ((-60, 0, "reusing the pre-commit hook's build"), (3600, 2, "older than the hook's build")):
        stamp = base / "prebuilt.json"
        stamp.write_text(json.dumps({"started": time.time() + offset, "services": [str(prebuilt / "app")]}))
        result = subprocess.run(["python3", str(REPO / "scripts/check-test-quality.py"), str(prebuilt)], text=True,
                                capture_output=True, env={**os.environ, "KBI_PREBUILT_SERVICES": str(stamp)})
        if result.returncode != status or text not in result.stdout + result.stderr:
            raise AssertionError(f"prebuilt {offset}: expected {status} with {text!r}, got {result.returncode}:\n"
                                 f"{result.stdout}{result.stderr}")

    undecided = base / "undecided"
    service(undecided, "app", {"thresholds": {"lineCoverage": 0.8}})
    check(undecided, 2, ("thresholds require thresholdsDecision",))

    pending = base / "pending"
    service(pending, "app", {"thresholds": {"lineCoverage": 0.8},
                             "thresholdsDecision": "knowledge/decisions/README.md"})
    check(pending, 2, ("must be an existing decided record",))

    gated = base / "gated"
    service(gated, "app", {"thresholds": {"lineCoverage": 0.8, "mutationScore": 0.5},
                           "thresholdsDecision": "knowledge/decisions/DEC-001-principle-verification-tooling.md"})
    check(gated, 1, ("lineCoverage: 75.0% (threshold 80%) [FAIL]", "mutationScore: 50.0% (threshold 50%) [PASS]"))

    escaping = base / "escaping"
    service(escaping, "app", {"jacocoReports": ["../outside.xml"]})
    check(escaping, 2, ("must stay inside the service",))

print("Test quality checks passed: explicit skip, report-only metrics from report-level totals, missing "
      "evidence, thresholds requiring a decided record, a failing threshold, and confined report paths.")
