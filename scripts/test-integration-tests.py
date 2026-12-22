#!/usr/bin/env python3
"""Verify the integration test evidence gate (scripts/check-integration-tests.py, DEC-007 Q3).

Fixture services with hand-written Failsafe reports:
- no declaration: explicit skip;
- every required rule tagged and passing, with conditional rules not applicable: pass;
- a required rule without a tag, a tagged test that did not run, a failed, an erroring and a
  skipped tagged test: fail;
- class-level tags, nested classes and parameterized test names match their report entries;
- a not-applicable unconditional rule, an unknown capability: invalid declaration;
- a capability the code shows but the declaration omits still requires its rules;
- missing reports and a failing build command: no evidence;
- waivers: only a decided record with the matching integration-test-decision block approves one;
- security rules (DEC-008): a security capability requires its rules, a test tagged with an
  equivalent rule counts for both, and a security rule's waiver needs an unexpired expiry date
  that the record repeats.
A real Spring Boot 4.2.0 build with the parent's Failsafe configuration then checks that the
report names Failsafe writes match the tags: a passing build passes, a @Disabled tagged test
fails the gate, and a failing tagged test fails the build.
Needs Maven on PATH and network access to Maven Central for the real build.
"""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import integration_tests  # noqa: E402

PACKAGE = "com.example.orders.bootstrap"
BASELINE_NA = '"notApplicable": {"START-004": "No infrastructure", "START-005": "No required properties"}'


def run(services):
    result = subprocess.run([sys.executable, str(REPO / "scripts/check-integration-tests.py"), str(services)],
                            text=True, capture_output=True)
    return result.returncode, result.stdout + result.stderr


def expect(services, status, *texts):
    code, output = run(services)
    if code != status or any(text not in output for text in texts):
        raise AssertionError(f"Expected {status} with {texts}, got {code}:\n{output}")


def service(root, declaration, test_source, cases, production=None):
    """A service with one *IT source and a Failsafe report holding (name, status, classname?) cases."""
    directory = root / "orders"
    if directory.exists():
        shutil.rmtree(directory)
    (directory / "src/test/java/com/example/orders/bootstrap").mkdir(parents=True)
    (directory / "integration-tests.json").write_text(declaration, encoding="utf-8")
    (directory / "src/test/java/com/example/orders/bootstrap/StartupIT.java").write_text(test_source, encoding="utf-8")
    for path, text in (production or {}).items():
        (directory / path).parent.mkdir(parents=True, exist_ok=True)
        (directory / path).write_text(text, encoding="utf-8")
    if cases is not None:
        reports = directory / "target/failsafe-reports"
        reports.mkdir(parents=True)
        body = []
        for case in cases:
            name, status = case[0], case[1]
            classname = case[2] if len(case) > 2 else f"{PACKAGE}.StartupIT"
            child = {"passed": "", "failed": "<failure message=\"boom\"/>", "error": "<error message=\"boom\"/>",
                     "skipped": "<skipped/>"}[status]
            body.append(f'<testcase name="{name}" classname="{classname}" time="0.01">{child}</testcase>')
        (reports / f"TEST-{PACKAGE}.StartupIT.xml").write_text(
            f'<?xml version="1.0"?><testsuite name="{PACKAGE}.StartupIT">{"".join(body)}</testsuite>',
            encoding="utf-8")
    return directory


SOURCE = f"""package {PACKAGE};

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;

class StartupIT {{
    @Test
    @Tag("START-001")
    void contextStarts() {{ }}

    @ParameterizedTest
    @Tag("START-002")
    void beansInitialize(String bean) {{ }}

    @Nested
    @Tag("START-003")
    class Injection {{
        @Test
        void succeeds() {{ }}
    }}
}}
"""
PASSING = [("contextStarts", "passed"), ("beansInitialize(String)[1]", "passed"),
           ("beansInitialize(String)[2]", "passed"), ("succeeds", "passed", f"{PACKAGE}.StartupIT$Injection")]
DECLARATION = '{"failsafeReports": ["target/failsafe-reports"], "capabilities": [], %s}' % BASELINE_NA

with tempfile.TemporaryDirectory(prefix="kbi integration ") as temporary:
    root = Path(temporary)
    services = root / "services"
    services.mkdir()
    expect(services, 0, "SKIP:")

    service(services, DECLARATION, SOURCE, PASSING)
    expect(services, 0, "required rules: 3; passed 3; failed 0; not applicable 2")

    service(services, DECLARATION, SOURCE.replace('    @Tag("START-001")\n', ""), PASSING)
    expect(services, 1, 'FAIL START-001: no @Tag("START-001") test in an *IT class')

    service(services, DECLARATION, SOURCE, PASSING[1:])
    expect(services, 1, f"FAIL START-001: tagged tests did not run: {PACKAGE}.StartupIT.contextStarts")

    for status in ("failed", "error", "skipped"):
        service(services, DECLARATION, SOURCE, [("contextStarts", status)] + PASSING[1:])
        expect(services, 1, f"FAIL START-001: {PACKAGE}.StartupIT.contextStarts {status}")

    service(services, DECLARATION, SOURCE, PASSING[:3])
    expect(services, 1, f"FAIL START-003: tagged tests did not run: {PACKAGE}.StartupIT$Injection")

    service(services, DECLARATION.replace('"START-004": "No infrastructure"', '"START-001": "Not needed"'),
            SOURCE, PASSING)
    expect(services, 2, "notApplicable cannot exempt START-001: it applies always")

    service(services, DECLARATION.replace('"capabilities": []', '"capabilities": ["kafka"]'), SOURCE, PASSING)
    expect(services, 2, "unknown capability 'kafka'")

    # The code shows a web adapter: rest-api rules are required although the declaration omits it.
    service(services, DECLARATION, SOURCE, PASSING, {
        "src/main/java/com/example/orders/adapter/in/web/OrderController.java":
            "package com.example.orders.adapter.in.web;\nclass OrderController { }\n"})
    expect(services, 1, "capabilities shown but not declared (also required here): rest-api",
           "FAIL API-001: no @Tag")

    service(services, DECLARATION, SOURCE, None)
    expect(services, 2, "no Failsafe reports in target/failsafe-reports (no evidence)")

    service(services, DECLARATION.replace("{", '{"buildCommand": ["false"], ', 1), SOURCE, PASSING)
    expect(services, 2, "build command failed with exit code 1")

    # The pre-commit hook's shared build (DEC-009): the check reuses it, but only with fresh reports.
    for offset, status, text in ((-60, 0, "reusing the pre-commit hook's build"), (3600, 2, "older than the hook's build")):
        stamp = root / "prebuilt.json"
        stamp.write_text(json.dumps({"started": time.time() + offset, "services": [str(services / "orders")]}))
        result = subprocess.run([sys.executable, str(REPO / "scripts/check-integration-tests.py"), str(services)],
                                text=True, capture_output=True, env={**os.environ, "KBI_PREBUILT_SERVICES": str(stamp)})
        if result.returncode != status or text not in result.stdout + result.stderr:
            raise AssertionError(f"prebuilt {offset}: expected {status} with {text!r}, got {result.returncode}:\n"
                                 f"{result.stdout}{result.stderr}")

    # Waivers: decided record with the scope approves; pending or other scopes do not.
    decisions = root / "repo/knowledge/decisions"
    decisions.mkdir(parents=True)
    block = '```integration-test-decision\n{"service": "orders", "rule": "START-001"}\n```\n'
    (decisions / "DEC-901-waiver.md").write_text("# DEC-901\n\n- Status: decided\n\n" + block, encoding="utf-8")
    (decisions / "DEC-902-pending.md").write_text("# DEC-902\n\n- Status: pending\n\n" + block, encoding="utf-8")
    (decisions / "DEC-903-other.md").write_text(
        "# DEC-903\n\n- Status: decided\n\n" + block.replace("orders", "billing"), encoding="utf-8")
    rules = {r["id"]: r for r in integration_tests.registry()["rules"]}
    repo = root / "repo"
    if integration_tests.waiver_problem(repo, "orders", "START-001", "knowledge/decisions/DEC-901-waiver.md", rules):
        raise AssertionError("A decided record with the matching block must approve the waiver")
    for record, text in (("DEC-902-pending", "is not decided"), ("DEC-903-other", "has no integration-test-decision"),
                         ("DEC-904-missing", "does not exist")):
        problem = integration_tests.waiver_problem(repo, "orders", "START-001", f"knowledge/decisions/{record}.md", rules)
        if not problem or text not in problem:
            raise AssertionError(f"{record} must not approve the waiver: {problem}")

    # Security rules (DEC-008 Q2): `encryption` requires DATA-03, DATA-06 and DATA-07.
    encrypted = SOURCE.replace('    @Nested', '    @Test\n    @Tag("DATA-03")\n    void encrypted() { }\n\n'
                               '    @Test\n    @Tag("DATA-06")\n    void rotated() { }\n\n    @Nested', 1)
    service(services, DECLARATION.replace('"capabilities": []', '"capabilities": ["encryption"]'), encrypted,
            PASSING + [("encrypted", "passed"), ("rotated", "passed")])
    expect(services, 1, "required rules: 6; passed 5; failed 1", 'FAIL DATA-07: no @Tag("DATA-07") test')

    # A test tagged with an equivalent rule counts for both (sameAs).
    same = integration_tests.aliases(integration_tests.registry())
    tagged = [{"class": f"{PACKAGE}.AuthIT", "method": "missingToken", "tags": ["AUTHN-003"]}]
    verdicts = integration_tests.evaluate({"AUTHN-01", "AUTHN-003", "AUTHN-04"}, tagged,
                                          [(f"{PACKAGE}.AuthIT", "missingToken", "passed")], same)
    if verdicts["AUTHN-01"][0] != "PASS" or verdicts["AUTHN-003"][0] != "PASS" \
            or verdicts["AUTHN-04"] != ("FAIL", 'no @Tag("AUTHN-04") test in an *IT class'):
        raise AssertionError(f"sameAs evidence: {verdicts}")
    if "(or AUTHN-003)" not in integration_tests.evaluate({"AUTHN-01"}, [], [], same)["AUTHN-01"][1]:
        raise AssertionError("A missing rule names its equivalent")

    # Security waivers expire (DEC-008 Q2).
    future = "2999-01-01"
    security_block = '```integration-test-decision\n{"service": "orders", "rule": "DATA-07", "expires": "%s"}\n```\n'
    (decisions / "DEC-905-security.md").write_text("# DEC-905\n\n- Status: decided\n\n" + security_block % future,
                                                   encoding="utf-8")
    (decisions / "DEC-906-expired.md").write_text("# DEC-906\n\n- Status: decided\n\n" + security_block % "2000-01-01",
                                                  encoding="utf-8")
    rules = {r["id"]: r for r in integration_tests.registry()["rules"]}
    if integration_tests.waiver_problem(repo, "orders", "DATA-07", "knowledge/decisions/DEC-905-security.md", rules,
                                        future):
        raise AssertionError("A decided, unexpired security waiver must approve")
    for record, expires, text in (("DEC-905-security", None, "needs an expiry date"),
                                  ("DEC-906-expired", "2000-01-01", "expired"),
                                  ("DEC-905-security", "2998-01-01", "has no integration-test-decision block")):
        problem = integration_tests.waiver_problem(repo, "orders", "DATA-07", f"knowledge/decisions/{record}.md",
                                                   rules, expires)
        if not problem or text not in problem:
            raise AssertionError(f"{record} with expiry {expires} must not approve: {problem}")

    # A real build: Spring Boot's parent runs Failsafe's integration-test and verify goals.
    if shutil.which("mvn") is None:
        raise SystemExit("Maven (mvn) is required on PATH")
    real = services / "orders"
    shutil.rmtree(real)
    (real / f"src/test/java/{PACKAGE.replace('.', '/')}").mkdir(parents=True)
    (real / "pom.xml").write_text("""<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-parent</artifactId><version>4.2.0</version>
  </parent>
  <groupId>com.example</groupId><artifactId>orders</artifactId><version>1.0.0</version>
  <dependencies>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-test</artifactId><scope>test</scope></dependency>
  </dependencies>
  <build><plugins><plugin><artifactId>maven-failsafe-plugin</artifactId></plugin></plugins></build>
</project>
""", encoding="utf-8")
    real_source = SOURCE.replace("void beansInitialize(String bean)",
                                 '@org.junit.jupiter.params.provider.ValueSource(strings = {"a", "b"})\n'
                                 "    void beansInitialize(String bean)")
    test_file = real / f"src/test/java/{PACKAGE.replace('.', '/')}/StartupIT.java"
    test_file.write_text(real_source, encoding="utf-8")
    (real / "integration-tests.json").write_text(DECLARATION.replace(
        "{", '{"buildCommand": ["mvn", "--batch-mode", "--no-transfer-progress", "verify"], ', 1), encoding="utf-8")
    expect(services, 0, "required rules: 3; passed 3; failed 0")

    test_file.write_text(real_source.replace("    @Test\n    @Tag(\"START-001\")",
                                             "    @Test\n    @org.junit.jupiter.api.Disabled\n    @Tag(\"START-001\")"),
                         encoding="utf-8")
    expect(services, 1, f"FAIL START-001: {PACKAGE}.StartupIT.contextStarts skipped")

    test_file.write_text(real_source.replace("void contextStarts() { }",
                                             "void contextStarts() { throw new AssertionError(\"boom\"); }"),
                         encoding="utf-8")
    expect(services, 2, "build command failed with exit code 1")

print("Integration test evidence checks passed: explicit skip; passing rules with class, nested and parameterized "
      "tags; missing tags, tests that did not run, failed, erroring and skipped tests; invalid not-applicable "
      "entries and capabilities; detected capabilities; missing reports and failed builds; waivers; security rules "
      "required by capability, equivalent rules and expiring security waivers; and a real "
      "Spring Boot 4.2.0 Failsafe build that passes, reports a disabled test as skipped and fails on a failing test.")
