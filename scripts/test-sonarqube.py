#!/usr/bin/env python3
"""Regression tests for source scope, external findings, and combined failure behavior."""
import contextlib
from datetime import date, timedelta
import fnmatch
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import tempfile
import time
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET

from sonar_reports import external_issues, module_from

REPO = Path(__file__).resolve().parents[1]
QUALITY = module_from(REPO / "scripts/check-quality.py")


class SonarQubeTest(unittest.TestCase):
    def setUp(self):
        # Run in the pre-commit hook or not, the fixtures never reuse a real build or hook result.
        environment = patch.dict(os.environ)
        environment.start()
        self.addCleanup(environment.stop)
        for name in ("KBI_PREBUILT_SERVICES", "KBI_HOOK_RESULTS"):
            os.environ.pop(name, None)
        self.temporary = tempfile.TemporaryDirectory(prefix="kbi sonar ")
        self.addCleanup(self.temporary.cleanup)
        self.repo = Path(self.temporary.name).resolve()
        for path in ("config/pmd", "config/sonarqube"):
            shutil.copytree(REPO / path, self.repo / path)
        self.service = self.repo / "services/demo"
        self.source = self.service / "src/main/java/example/demo/domain/Event.java"
        self.source.parent.mkdir(parents=True)
        self.source.write_text("package example.demo.domain;\nclass Event {}\n", encoding="utf-8")
        (self.service / "architecture.json").write_text(json.dumps({
            "basePackage": "example.demo", "buildCommand": ["javac"],
            "classDirectories": ["target/classes"],
        }))
        self.configure()
        self.classes = self.service / "target/classes"
        self.classes.mkdir(parents=True)
        (self.classes / "Event.class").write_bytes(b"fixture")
        self.output = self.repo / QUALITY.REPORTS
        self.output.mkdir(parents=True)
        self.pmd = self.output / "pmd.xml"
        self.architecture = self.output / "architecture.xml"
        self.write_reports()

    def configure(self, libraries=None, coverage=None):
        (self.service / "sonar.json").write_text(json.dumps({
            "javaSource": "21", "libraries": libraries or [],
            "coverage": coverage or {"buildCommand": ["coverage-build"],
                                     "jacocoReports": ["target/site/jacoco/jacoco.xml"]},
        }))

    def checks(self, status=lambda command: 0, coverage_status=0, write_coverage=True, **reports):
        """A subprocess.run stand-in: the coverage build writes its report; other checks write theirs."""
        def run(command, **kwargs):
            if command[0] == "coverage-build":
                if write_coverage:
                    jacoco = self.service / "target/site/jacoco/jacoco.xml"
                    jacoco.parent.mkdir(parents=True, exist_ok=True)
                    jacoco.write_text("<report/>")
                return type("Result", (), {"returncode": coverage_status})()
            if reports is not None:
                self.write_reports(**reports)
            return type("Result", (), {"returncode": status(command)})()
        return run

    def write_reports(self, suppression=False, error=False):
        root = ET.Element("pmd", xmlns="http://pmd.sourceforge.net/report/2.0.0")
        source = ET.SubElement(root, "file", name=str(self.source))
        ET.SubElement(source, "violation", rule="TooManyMethods", beginline="2", endline="2").text = "Split responsibilities"
        if suppression:
            ET.SubElement(root, "suppressedviolation", filename=str(self.source), msg="Hidden finding")
        if error:
            ET.SubElement(root, "error", filename=str(self.source), msg="Parse failed")
        ET.ElementTree(root).write(self.pmd, encoding="utf-8")
        root = ET.Element("architecture")
        ET.SubElement(root, "violation", file=str(self.source), message='Core -> adapter <store> & "I/O"')
        ET.ElementTree(root).write(self.architecture, encoding="utf-8")

    def report(self):
        return external_issues(self.repo, [self.source], self.pmd, self.architecture)

    def test_findings_include_both_engines_and_valid_relative_locations(self):
        report = self.report()
        self.assertEqual({"pmd", "archunit"}, {rule["engineId"] for rule in report["rules"]})
        self.assertEqual(2, len(report["issues"]))
        for issue in report["issues"]:
            self.assertEqual(self.source.relative_to(self.repo).as_posix(), issue["primaryLocation"]["filePath"])
        self.assertIn("<store>", report["issues"][0]["primaryLocation"]["message"])

    def test_suppressed_finding_is_visible_without_inventing_line_number(self):
        self.write_reports(suppression=True)
        finding = next(i for i in self.report()["issues"] if "Suppression" in i["ruleId"])
        self.assertNotIn("textRange", finding["primaryLocation"])

    def test_approved_pmd_finding_remains_visible_with_decision_reference(self):
        entry = {
            "file": self.source.relative_to(self.repo).as_posix(), "rule": "TooManyMethods",
            "beginLine": 2, "endLine": 2, "sha256": hashlib.sha256(self.source.read_bytes()).hexdigest(),
            "decision": "knowledge/decisions/DEC-001-test.md",
            "expires": (date.today() + timedelta(days=1)).isoformat(),
        }
        decision = self.repo / entry["decision"]
        decision.parent.mkdir(parents=True)
        decision.write_text("- Status: decided\n\n```pmd-exception\n" + json.dumps(entry) + "\n```\n")
        (self.repo / "config/pmd/exceptions.json").write_text(json.dumps([entry]))
        report = self.report()
        finding = next(item for item in report["issues"] if item["ruleId"] == "pmd-TooManyMethods")
        self.assertIn(entry["decision"], finding["primaryLocation"]["message"])
        self.assertEqual(2, len(report["issues"]))

    def test_out_of_scope_path_and_processing_errors_fail(self):
        with self.assertRaisesRegex(ValueError, "outside analysis scope"):
            external_issues(self.repo, [], self.pmd, self.architecture)
        self.write_reports(error=True)
        with self.assertRaisesRegex(ValueError, "processing errors"):
            self.report()

    def test_missing_malformed_and_unmapped_reports_fail(self):
        self.architecture.write_text('<architecture><violation class="generated.Missing"/></architecture>')
        with self.assertRaisesRegex(ValueError, "no analyzed source"):
            self.report()
        self.architecture.write_text("broken XML")
        with self.assertRaises(ET.ParseError):
            self.report()
        self.architecture.unlink()
        with self.assertRaises(FileNotFoundError):
            self.report()

    def test_invalid_line_ranges_fail(self):
        self.pmd.write_text(self.pmd.read_text().replace('endline="2"', 'endline="20"'))
        with self.assertRaisesRegex(ValueError, "line range"):
            self.report()

    def test_sources_exclude_tests_build_output_and_repository_tooling(self):
        for path in ("services/demo/src/test/java/Test.java", "services/demo/target/src/main/java/Generated.java",
                     "tools/example/src/main/java/Tool.java"):
            target = self.repo / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text("class Fixture {}")
        sources, values = QUALITY.analysis_inputs(self.repo)
        self.assertEqual([self.source], sources)
        self.assertEqual("services/demo/target/classes", values["sonar.java.binaries"])
        # SonarQube Cloud ignores sonar.sources and sonar.inclusions; exclusions keep everything else out.
        self.assertEqual(values["sonar.sources"], values["sonar.inclusions"])
        self.assertEqual(self.source.relative_to(self.repo).as_posix(), values["sonar.inclusions"])
        (self.repo / "README.md").write_text("# Fixture\n")
        (self.source.parent / "notes.txt").write_text("beside a production source\n")
        (self.repo / "config/semgrep/tests").mkdir(parents=True, exist_ok=True)
        (self.repo / "config/semgrep/tests/insecure.java").write_text("class Insecure {}")
        exclusions = QUALITY.scope_exclusions(self.repo, sources)
        source = self.source.relative_to(self.repo).as_posix()
        for path in ("README.md", "config/semgrep/tests/insecure.java", "tools/example/src/main/java/Tool.java",
                     "services/demo/src/test/java/Test.java", "services/demo/target/src/main/java/Generated.java",
                     (self.source.parent / "notes.txt").relative_to(self.repo).as_posix()):
            self.assertTrue(any(fnmatch.fnmatch(path, pattern.replace("/**", "/*")) or path == pattern
                                for pattern in exclusions), f"{path} is not excluded: {exclusions}")
        self.assertFalse(any(source == pattern or fnmatch.fnmatch(source, pattern.replace("/**", "/*"))
                             for pattern in exclusions), exclusions)

    def test_missing_configuration_bytecode_and_dependencies_fail(self):
        self.configure(["target/dependency/*.jar"])
        with self.assertRaisesRegex(ValueError, "matches no files"):
            QUALITY.analysis_inputs(self.repo)
        jar = self.service / "target/dependency/example.jar"
        jar.parent.mkdir()
        jar.write_bytes(b"fixture")
        self.assertEqual("services/demo/target/dependency/example.jar",
                         QUALITY.analysis_inputs(self.repo)[1]["sonar.java.libraries"])
        self.configure(["../*.jar"])
        with self.assertRaisesRegex(ValueError, "inside"):
            QUALITY.analysis_inputs(self.repo)
        self.configure()
        (self.classes / "Event.class").unlink()
        with self.assertRaisesRegex(ValueError, "bytecode"):
            QUALITY.analysis_inputs(self.repo)
        (self.service / "sonar.json").unlink()
        with self.assertRaises(FileNotFoundError):
            QUALITY.analysis_inputs(self.repo)

    def test_prepare_publishes_violations_but_final_verification_fails(self):
        run = self.checks(lambda command: 4 if "structure" in command[0] else 1, suppression=True)
        with patch.object(QUALITY.subprocess, "run", side_effect=run):
            status = QUALITY.prepare(self.repo)
        self.assertEqual(1, QUALITY.verification_status(status))
        properties = (self.output / "sonar-project.properties").read_text()
        self.assertIn("sonar.qualitygate.wait=true", properties)
        self.assertIn("sonar.externalIssuesReportPaths=", properties)
        self.assertNotIn("sonar.token", properties)
        self.assertIn("sonar.coverage.jacoco.xmlReportPaths=services/demo/target/site/jacoco/jacoco.xml", properties)
        self.assertTrue((self.output / "external-issues.json").is_file())

    def test_coverage_build_failure_or_missing_report_blocks_publication(self):
        for options, message in (({"coverage_status": 1}, "Coverage build failed"),
                                 ({"write_coverage": False}, "missing or stale")):
            with self.subTest(**options):
                stale = self.service / "target/site/jacoco/jacoco.xml"
                stale.parent.mkdir(parents=True, exist_ok=True)
                stale.write_text("<report/>")
                os.utime(stale, (0, 0))  # an old report from an earlier build must not be published
                with patch.object(QUALITY.subprocess, "run", side_effect=self.checks(**options)), \
                     contextlib.redirect_stdout(io.StringIO()):
                    with self.assertRaisesRegex(ValueError, message):
                        QUALITY.prepare(self.repo)
                self.assertFalse((self.output / "sonar-project.properties").exists())

    def test_coverage_reuses_the_hook_build_only_with_fresh_reports(self):
        jacoco = self.service / "target/site/jacoco/jacoco.xml"
        jacoco.parent.mkdir(parents=True, exist_ok=True)
        jacoco.write_text("<report/>")
        stamp = self.repo / "prebuilt.json"
        for offset, fresh in ((-60, True), (3600, False)):
            with self.subTest(offset=offset):
                stamp.write_text(json.dumps({"started": time.time() + offset, "services": [str(self.service)]}))
                with patch.object(QUALITY.subprocess, "run") as run, \
                     patch.dict(os.environ, {"KBI_PREBUILT_SERVICES": str(stamp)}), \
                     contextlib.redirect_stdout(io.StringIO()):
                    if fresh:
                        self.assertEqual(["services/demo/target/site/jacoco/jacoco.xml"],
                                         QUALITY.coverage_reports(self.repo, [self.source]))
                    else:
                        with self.assertRaisesRegex(ValueError, "missing or stale"):
                            QUALITY.coverage_reports(self.repo, [self.source])
                    run.assert_not_called()

    def test_hook_pmd_and_archunit_results_are_reused_only_when_fresh(self):
        hook = self.repo / "hook"
        hook.mkdir()
        pmd_txt, pmd_xml, architecture = hook / "structure.txt", hook / "structure.xml", hook / "architecture.xml"
        pmd_txt.write_text("PMD summary\n")
        shutil.copyfile(self.pmd, pmd_xml)
        shutil.copyfile(self.architecture, architecture)
        results = self.repo / "results.json"
        for started, reused in ((time.time() - 60, True), (time.time() + 3600, False)):
            with self.subTest(reused=reused):
                results.write_text(json.dumps({"started": started, "checks": {
                    "structure (PMD)": {"exit": 0, "reports": [str(pmd_txt), str(pmd_xml)]},
                    "architecture (ArchUnit)": {"exit": 1, "reports": [str(architecture)]}}}))
                commands = []
                checks = self.checks(lambda command: 0)

                def run(command, **kwargs):
                    commands.append(command[0])
                    return checks(command, **kwargs)
                with patch.object(QUALITY.subprocess, "run", side_effect=run), \
                     patch.dict(os.environ, {"KBI_HOOK_RESULTS": str(results)}), \
                     contextlib.redirect_stdout(io.StringIO()):
                    status = QUALITY.prepare(self.repo)
                ran = [c for c in commands if "check-" in c]
                if reused:
                    self.assertEqual([], ran)
                    self.assertEqual((1, 0), (status["architecture"], status["pmd"]))
                    self.assertEqual("PMD summary\n", (self.output / "pmd.txt").read_text())
                    self.assertTrue((self.output / "architecture.xml").is_file())
                else:
                    self.assertEqual(2, len(ran), commands)
                    self.assertEqual((0, 0), (status["architecture"], status["pmd"]))

    def test_coverage_configuration_is_validated(self):
        for coverage in ({"buildCommand": [], "jacocoReports": ["r.xml"]},
                         {"buildCommand": ["b"], "jacocoReports": ["../r.xml"]},
                         {"buildCommand": ["b"], "jacocoReports": ["/tmp/r.xml"]},
                         {"buildCommand": ["b"]}):
            with self.subTest(coverage=coverage):
                self.configure(coverage=coverage)
                with self.assertRaisesRegex(ValueError, "coverage"):
                    QUALITY.analysis_inputs(self.repo)
        (self.service / "sonar.json").write_text(json.dumps({"javaSource": "21", "libraries": []}))
        with self.assertRaisesRegex(ValueError, "coverage"):
            QUALITY.analysis_inputs(self.repo)

    def test_prepare_does_not_reuse_stale_report_when_build_fails(self):
        (self.output / "sonar-project.properties").write_text("stale")
        def run(command, **kwargs):
            return type("Result", (), {"returncode": 0 if "structure" in command[0] else 1})()
        with patch.object(QUALITY.subprocess, "run", side_effect=run):
            with self.assertRaises(FileNotFoundError):
                QUALITY.prepare(self.repo)
        self.assertFalse((self.output / "sonar-project.properties").exists())

    def test_empty_tree_is_explicit_skip_and_clears_publishable_properties(self):
        self.source.unlink()
        (self.output / "sonar-project.properties").write_text("stale")
        with patch.object(QUALITY.subprocess, "run") as run:
            with contextlib.redirect_stdout(io.StringIO()) as output:
                status = QUALITY.prepare(self.repo)
            run.assert_not_called()
        self.assertTrue(status["skipped"])
        self.assertIn("SKIP", output.getvalue())
        self.assertFalse((self.output / "sonar-project.properties").exists())

    def test_local_scan_failure_or_local_failure_cannot_pass(self):
        for local_failure, scanner_status in ((False, 1), (True, 0), (False, 0)):
            with self.subTest(local_failure=local_failure, scanner_status=scanner_status):
                status = {"skipped": False, "pmd": 4 if local_failure else 0, "architecture": 0}
                with patch.object(QUALITY, "prepare", return_value=status), \
                     patch.object(QUALITY, "scanner_command", return_value=["sonar-scanner"]), \
                     patch.object(QUALITY, "local_branch", return_value="dev"), \
                     patch.object(QUALITY.subprocess, "run") as run, \
                     patch.dict(os.environ, {"SONAR_HOST_URL": "https://sonar.example", "SONAR_TOKEN": "test-token"}), \
                     patch("sys.argv", ["check-quality.py"]):
                    run.return_value.returncode = scanner_status
                    self.assertEqual(int(local_failure or scanner_status != 0), QUALITY.main())
                    self.assertNotIn("test-token", str(run.call_args))

    def test_organization_is_written_and_validated(self):
        run = self.checks()
        with patch.object(QUALITY.subprocess, "run", side_effect=run), \
             patch.dict(os.environ, {"SONAR_ORGANIZATION": "kbi-org"}), \
             contextlib.redirect_stdout(io.StringIO()):
            QUALITY.prepare(self.repo)
        self.assertIn("sonar.organization=kbi-org", (self.output / "sonar-project.properties").read_text())
        with patch.object(QUALITY.subprocess, "run", side_effect=run), \
             patch.dict(os.environ, {"SONAR_ORGANIZATION": "Bad Org!"}), \
             contextlib.redirect_stdout(io.StringIO()):
            with self.assertRaisesRegex(ValueError, "SONAR_ORGANIZATION"):
                QUALITY.prepare(self.repo)

    def test_cloud_without_organization_fails_before_scanner(self):
        for url, organization, scans in (("https://sonarcloud.io", "", False), ("https://sonarqube.us/", "", False),
                                         ("https://sonarcloud.io", "kbi-org", True),
                                         ("https://sonar.example", "", True)):
            with self.subTest(url=url, organization=organization), \
                 patch.object(QUALITY, "prepare", return_value={"skipped": False, "pmd": 0, "architecture": 0}), \
                 patch.object(QUALITY, "scanner_command", return_value=["sonar-scanner"]), \
                 patch.object(QUALITY, "local_branch", return_value="dev"), \
                 patch.object(QUALITY.subprocess, "run") as run, \
                 patch.dict(os.environ, {"SONAR_HOST_URL": url, "SONAR_TOKEN": "test-token",
                                         "SONAR_ORGANIZATION": organization}), \
                 patch("sys.argv", ["check-quality.py"]), contextlib.redirect_stderr(io.StringIO()):
                run.return_value.returncode = 0
                self.assertEqual(0 if scans else 1, QUALITY.main())
                self.assertEqual(scans, run.called)

    def test_local_analysis_is_published_under_the_checked_out_branch(self):
        environment = {"SONAR_HOST_URL": "https://sonar.example", "SONAR_TOKEN": "test-token"}
        for ci, branch, expected in (("", "dev", "-Dsonar.branch.name=dev"), ("", "main", "-Dsonar.branch.name=main"),
                                     ("true", "dev", None), ("", None, "detached")):
            with self.subTest(ci=ci, branch=branch), \
                 patch.object(QUALITY, "prepare", return_value={"skipped": False, "pmd": 0, "architecture": 0}), \
                 patch.object(QUALITY, "scanner_command", return_value=["sonar-scanner"]), \
                 patch.object(QUALITY, "local_branch", return_value=branch), \
                 patch.object(QUALITY.subprocess, "run") as run, \
                 patch.dict(os.environ, {**environment, "CI": ci}), \
                 patch("sys.argv", ["check-quality.py"]), contextlib.redirect_stderr(io.StringIO()) as errors:
                run.return_value.returncode = 0
                status = QUALITY.main()
                if expected == "detached":
                    self.assertEqual(1, status)
                    self.assertFalse(run.called)
                    self.assertIn("HEAD is detached", errors.getvalue())
                    continue
                self.assertEqual(0, status)
                command = run.call_args.args[0]
                branch_arguments = [part for part in command if part.startswith("-Dsonar.branch.name=")]
                self.assertEqual([expected] if expected else [], branch_arguments)

    def test_local_branch_reads_the_checked_out_branch(self):
        for returncode, stdout, expected in ((0, "dev\n", "dev"), (1, "", None), (0, "\n", None)):
            with self.subTest(returncode=returncode), patch.object(QUALITY.subprocess, "run") as run:
                run.return_value.returncode, run.return_value.stdout = returncode, stdout
                self.assertEqual(expected, QUALITY.local_branch())

    def test_missing_credentials_fail_before_scanner(self):
        with patch.object(QUALITY, "prepare", return_value={"skipped": False, "pmd": 0, "architecture": 0}), \
             patch.object(QUALITY.subprocess, "run") as run, \
             patch.dict(os.environ, {"SONAR_TOKEN": ""}), \
             patch("sys.argv", ["check-quality.py"]):
            self.assertEqual(1, QUALITY.main())
            run.assert_not_called()


if __name__ == "__main__":
    unittest.main(verbosity=2)
