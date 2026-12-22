#!/usr/bin/env python3
"""Check runner configuration failures and real passing/failing application builds."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import unittest
import xml.etree.ElementTree as ET

REPO = Path(__file__).resolve().parents[1]


class ArchitectureRunnerTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix="kbi archunit ")
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.report = self.root / "architecture.xml"
        self.service = self.root / "demo"
        self.source = self.service / "src/main/java/example/demo/domain/model/Event.java"
        self.source.parent.mkdir(parents=True)
        self.source.write_text("package example.demo.domain.model; public class Event {}")
        self.config = {
            "basePackage": "example.demo",
            "buildCommand": [sys.executable, "compile.py"],
            "classDirectories": ["target/classes"],
        }
        (self.service / "compile.py").write_text('''\
from pathlib import Path
import shutil
import subprocess
shutil.rmtree("target/classes", ignore_errors=True)
Path("target/classes").mkdir(parents=True)
subprocess.run(["javac", "--release", "21", "-d", "target/classes", *map(str, Path("src/main/java").rglob("*.java"))], check=True)
''')

    def configure(self):
        (self.service / "architecture.json").write_text(json.dumps(self.config))

    def run_check(self, expected_status, expected_text, **env):
        result = subprocess.run([str(REPO / "scripts/check-architecture.sh"), str(self.root)],
                                cwd=self.root, text=True, capture_output=True,
                                env=dict(os.environ, ARCHUNIT_REPORT_FILE=str(self.report), **env))
        output = result.stdout + result.stderr
        self.assertEqual(expected_status, result.returncode, output)
        self.assertIn(expected_text, output)

    def test_missing_configuration_fails(self):
        self.run_check(1, "missing architecture.json")

    def test_missing_class_output_fails(self):
        self.report.write_text("stale report")
        self.config["buildCommand"] = [sys.executable, "-c", "pass"]
        self.configure()
        self.run_check(1, "Missing or empty production classes")
        self.assertFalse(self.report.exists())

    def test_build_failure_is_not_skipped(self):
        self.config["buildCommand"] = [sys.executable, "-c", "raise SystemExit(7)"]
        self.configure()
        self.run_check(1, "returned non-zero exit status 7")

    def test_output_cannot_escape_application(self):
        self.config["classDirectories"] = ["../external/classes"]
        self.configure()
        self.run_check(1, "class directory must stay inside the application")

    def test_test_classes_are_not_production_output(self):
        self.config["classDirectories"] = ["build/classes/java/test"]
        self.configure()
        self.run_check(1, "configure compiled production output")

    def test_partial_compilation_cannot_hide_a_violation(self):
        self.configure()
        bad = self.source.with_name("Bad.java")
        bad.write_text("package example.demo.domain.model; public class Bad { "
                       "example.demo.adapter.out.persistence.Storage storage; }")
        storage = self.service / "src/main/java/example/demo/adapter/out/persistence/Storage.java"
        storage.parent.mkdir(parents=True)
        storage.write_text("package example.demo.adapter.out.persistence; public class Storage {}")
        (self.service / "compile.py").write_text(
            'from pathlib import Path\nimport subprocess\n'
            'Path("target/classes").mkdir(parents=True, exist_ok=True)\n'
            'subprocess.run(["javac", "-d", "target/classes", '
            '"src/main/java/example/demo/domain/model/Event.java"], check=True)\n')
        self.run_check(1, "Uncompiled production declaration")

    def test_noop_build_cannot_reuse_stale_bytecode(self):
        subprocess.run([sys.executable, "compile.py"], cwd=self.service, check=True)
        self.source.write_text("package example.demo.domain.model; public class Event { "
                               "java.sql.Connection connection; }")
        self.config["buildCommand"] = [sys.executable, "-c", "pass"]
        self.configure()
        self.run_check(1, "Missing or empty production classes")

    def test_hook_build_is_reused_only_with_fresh_bytecode(self):
        # The pre-commit hook built the service (DEC-009); the runner must not build it again.
        subprocess.run([sys.executable, "compile.py"], cwd=self.service, check=True)
        self.config["buildCommand"] = [sys.executable, "-c", "raise SystemExit(7)"]
        self.configure()
        stamp = self.root / "prebuilt.json"
        for offset, status, text in ((-60, 0, "Reusing the hook's build of demo"),
                                     (3600, 1, "older than the hook's build")):
            stamp.write_text(json.dumps({"started": time.time() + offset, "services": [str(self.service)]}))
            self.run_check(status, text, KBI_PREBUILT_SERVICES=str(stamp))

    def test_actual_compilation_passes_then_forbidden_dependency_fails(self):
        self.configure()
        self.run_check(0, "ArchUnit passed for 1 application(s)")
        self.assertEqual(0, len(ET.parse(self.report).getroot()))
        target = self.service / "src/main/java/example/demo/adapter/out/persistence/Storage.java"
        target.parent.mkdir(parents=True)
        target.write_text("package example.demo.adapter.out.persistence; public class Storage {}")
        self.source.write_text("package example.demo.domain.model; public class Event { "
                               "example.demo.adapter.out.persistence.Storage storage; }")
        self.run_check(1, "Forbidden responsibility dependency: domain -> adapter.out")
        findings = ET.parse(self.report).getroot().findall("violation")
        self.assertTrue(findings)
        self.assertTrue(all(Path(finding.attrib["file"]).resolve() == self.source.resolve() for finding in findings))


if __name__ == "__main__":
    unittest.main(verbosity=2)
