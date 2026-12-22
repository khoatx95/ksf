#!/usr/bin/env python3
"""Verify the Semgrep rules and runner.

1. Annotated fixtures (config/semgrep/tests): every line after a `ruleid: <id>` comment must
   produce exactly that finding, and no line after an `ok: <id>` comment may produce it.
2. The runner: an explicit skip for an empty tree, success for clean sources, failure for a
   violation, test sources (src/test/) out of scope, inline nosemgrep comments ignored, and scan
   errors failing the gate.
"""
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
FIXTURES = REPO / "config/semgrep/tests"
ANNOTATION = re.compile(r"(?:#|//)\s*(ruleid|ok):\s*(\S+)")


def run(source_root, report):
    return subprocess.run([str(REPO / "scripts/check-semgrep.sh"), str(source_root)],
                          env={**os.environ, "SEMGREP_REPORT_FILE": str(report)},
                          text=True, capture_output=True)


def rule_id(check_id):
    return check_id[check_id.index("kbi."):]


def expected_findings():
    expected, forbidden = set(), set()
    for path in sorted(FIXTURES.iterdir()):
        lines = path.read_text(encoding="utf-8").splitlines()
        for number, line in enumerate(lines, start=1):
            match = ANNOTATION.search(line)
            if match:
                key = (path.name, number + 1, match.group(2))
                (expected if match.group(1) == "ruleid" else forbidden).add(key)
    return expected, forbidden


with tempfile.TemporaryDirectory(prefix="kbi semgrep ") as temporary:
    base = Path(temporary)
    report = base / "semgrep.json"

    result = run(FIXTURES, report)
    if result.returncode != 1:
        raise AssertionError(f"Fixtures with findings must fail with 1, got {result.returncode}\n"
                             f"{result.stdout}\n{result.stderr}")
    actual = {(Path(r["path"]).name, r["start"]["line"], rule_id(r["check_id"]))
              for r in json.loads(report.read_text())["results"]}
    expected, forbidden = expected_findings()
    if not expected or not forbidden:
        raise AssertionError("Fixtures must contain both ruleid and ok annotations")
    missing, unexpected = expected - actual, actual & forbidden
    extra = actual - expected - forbidden
    if missing or unexpected or extra:
        raise AssertionError(f"Missing: {sorted(missing)}\nOn ok lines: {sorted(unexpected)}\n"
                             f"Unannotated: {sorted(extra)}")

    empty = base / "empty"
    empty.mkdir()
    result = run(empty, report)
    if result.returncode != 0 or "SKIP:" not in result.stdout:
        raise AssertionError(f"An empty tree must report an explicit skip\n{result.stdout}{result.stderr}")

    clean = base / "clean"
    (clean / "app/src/main/java").mkdir(parents=True)
    (clean / "app/src/main/java/Config.java").write_text(
        "class Config { private final String password; Config(String password) { this.password = password; } }\n")
    (clean / "app/src/main/resources").mkdir(parents=True)
    (clean / "app/src/main/resources/application.yaml").write_text(
        "spring:\n  datasource:\n    password: ${DB_PASSWORD}\n")
    # Test sources may contain fake credentials; they are out of scope.
    (clean / "app/src/test/java").mkdir(parents=True)
    (clean / "app/src/test/java/Fixture.java").write_text('class Fixture { String password = "test"; }\n')
    result = run(clean, report)
    if result.returncode != 0:
        raise AssertionError(f"Clean sources must pass\n{result.stdout}{result.stderr}")

    (clean / "app/src/main/resources/application.yaml").write_text(
        "spring:\n  datasource:\n    password: changeit\n")
    result = run(clean, report)
    if result.returncode != 1 or "kbi.config.hardcoded-secret" not in result.stdout:
        raise AssertionError(f"A literal password in production config must fail\n{result.stdout}{result.stderr}")

    # An inline nosemgrep comment does not suppress a finding: exceptions need a decided record.
    (clean / "app/src/main/resources/application.yaml").write_text(
        "spring:\n  datasource:\n    password: ${DB_PASSWORD}\n")
    (clean / "app/src/main/java/Digest.java").write_text(
        "import java.security.MessageDigest;\n\nclass Digest { Object md5() throws Exception {\n"
        "    return MessageDigest.getInstance(\"MD5\"); // nosemgrep\n} }\n")
    result = run(clean, report)
    if result.returncode != 1 or "kbi.java.weak-cryptography" not in result.stdout:
        raise AssertionError(f"nosemgrep must not suppress a finding\n{result.stdout}{result.stderr}")

    # Scan errors (a timed-out rule, a file Semgrep could not analyze) fail: an incomplete scan
    # never passes (DEC-008). Synthetic reports, because timeouts cannot be forced reliably.
    reporter = REPO / "scripts/semgrep-report.py"
    for name, report, status, text in (
        ("clean", {"results": [], "errors": []}, 0, ""),
        ("timeout", {"results": [], "errors": [{"type": "Timeout", "level": "warn",
                                                 "message": "Timeout when running kbi.java.sql-injection"}]},
         2, "could not finish the scan"),
        ("parse", {"results": [], "errors": [{"type": "Syntax error", "level": "warn",
                                               "message": "Syntax error at line 3"}]},
         2, "Syntax error at line 3"),
    ):
        path = base / f"report-{name}.json"
        path.write_text(json.dumps(report), encoding="utf-8")
        result = subprocess.run([sys.executable, str(reporter), str(path)], text=True, capture_output=True)
        if result.returncode != status or text not in result.stdout:
            raise AssertionError(f"Report {name}: expected {status} and '{text}', got "
                                 f"{result.returncode}\n{result.stdout}{result.stderr}")
    unreadable = base / "report-unreadable.json"
    unreadable.write_text("{", encoding="utf-8")
    if subprocess.run([sys.executable, str(reporter), str(unreadable)], capture_output=True).returncode != 1:
        raise AssertionError("An unreadable report must fail with 1")

print(f"Semgrep checks passed: {len(expected)} expected findings and {len(forbidden)} ok cases in the "
      "annotated fixtures, explicit skip, clean sources, test-source scope, a failing violation, an ignored "
      "nosemgrep comment, and incomplete scans (timeouts, unanalyzed files, unreadable reports) failing.")
