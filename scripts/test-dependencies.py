#!/usr/bin/env python3
"""Verify the dependency gates (DEC-002; DEC-008 Q6 and Q7) and scripts/check-dependencies.sh.

Gate cases use synthetic Trivy reports and a temporary policy repository, so no real
exception or decision is ever created in the workspace:
- a CRITICAL or HIGH vulnerability with a fixed version fails; without a fix, or MEDIUM, passes;
- an exact, unexpired exception cited by a decided record passes and stays visible;
- expired, pending, out-of-scope or example-only approvals do not;
- a package whose licenses are all forbidden fails; a dual-licensed package with another
  option, restricted and reciprocal licenses pass; license exceptions follow the same rules.
End to end: an empty tree is an explicit skip, log4j-core 2.14.1 (CVE-2021-44228, CRITICAL,
fixed in 2.15.0) fails, and an AGPL dependency fails while dual-licensed Logback passes. That
part needs network for Trivy's database and Maven Central.
"""
from datetime import date, timedelta
import importlib.util
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
spec = importlib.util.spec_from_file_location("dependency_gate", REPO / "scripts/dependency-gate.py")
gate_module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate_module)

LICENSE_POM = """<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.example</groupId><artifactId>app</artifactId><version>1.0.0</version>
  <dependencies>
    <dependency><groupId>com.itextpdf</groupId><artifactId>kernel</artifactId><version>8.0.5</version></dependency>
    <dependency><groupId>ch.qos.logback</groupId><artifactId>logback-classic</artifactId><version>1.5.18</version></dependency>
  </dependencies>
</project>
"""
POM = """<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.example</groupId><artifactId>app</artifactId><version>1.0.0</version>
  <dependencies>
    <dependency><groupId>org.apache.logging.log4j</groupId><artifactId>log4j-core</artifactId><version>2.14.1</version></dependency>
  </dependencies>
</project>
"""


def vulnerability(identifier, severity, fixed):
    return {"VulnerabilityID": identifier, "PkgName": "com.example:lib", "InstalledVersion": "1.0.0",
            "FixedVersion": fixed, "Severity": severity}


def write(root, path, content):
    target = root / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, encoding="utf-8")


def gate_cases(base):
    policy = base / "policy"
    report = base / "synthetic.json"

    def run(findings, entries=(), status="decided", scope=None, expected=0, texts=(), licenses=(),
            license_entries=(), absent=()):
        write(policy, "config/trivy/exceptions.json", json.dumps(list(entries)))
        write(policy, "config/trivy/license-exceptions.json", json.dumps(list(license_entries)))
        for entry, kind in [(e, "trivy-exception") for e in entries] + \
                [(e, "trivy-license-exception") for e in license_entries]:
            block = json.dumps(scope if scope is not None else entry)
            write(policy, entry["decision"], f"# Test-only decision\n- Status: {status}\n"
                  f"```{kind}\n{block}\n```\n")
        write(base, report.name, json.dumps({"Results": [
            {"Target": "app/pom.xml", "Class": "lang-pkgs", "Vulnerabilities": findings},
            {"Target": "app/pom.xml", "Class": "license", "Licenses": list(licenses)}]}))
        out = io.StringIO()
        actual = gate_module.gate(report, policy, out)
        if actual != expected or any(text not in out.getvalue() for text in texts) \
                or any(text in out.getvalue() for text in absent):
            raise AssertionError(f"Expected {expected} with {texts}, got {actual}:\n{out.getvalue()}")
        return out.getvalue()

    critical = vulnerability("CVE-0000-0001", "CRITICAL", "1.0.1")
    run([critical], expected=1, texts=("BLOCKING app/pom.xml: com.example:lib 1.0.0: CVE-0000-0001",))
    run([vulnerability("CVE-0000-0003", "HIGH", "1.0.1")], expected=1,
        texts=("BLOCKING app/pom.xml: com.example:lib 1.0.0: CVE-0000-0003 (HIGH, fixed in 1.0.1)",))
    # CRITICAL fails even without a fix; HIGH without a fix and lower severities are reported (DEC-013 K33 Q3).
    unfixed = vulnerability("CVE-0000-0002", "CRITICAL", "")
    run([unfixed], expected=1, texts=("BLOCKING app/pom.xml: com.example:lib 1.0.0: CVE-0000-0002 (CRITICAL, no fix yet)",))
    run([vulnerability("CVE-0000-0004", "HIGH", ""), vulnerability("CVE-0000-0005", "MEDIUM", "1.0.1")],
        texts=("HIGH 1, MEDIUM 1",), absent=("BLOCKING",))
    run([], texts=("Known vulnerabilities: none",))

    accepted = {"target": "app/pom.xml", "package": "com.example:lib", "installedVersion": "1.0.0",
                "vulnerability": "CVE-0000-0001", "decision": "knowledge/decisions/DEC-999-test.md",
                "expires": (date.today() + timedelta(days=30)).isoformat()}
    run([critical], [accepted], texts=("APPROVED knowledge/decisions/DEC-999-test.md app/pom.xml",))
    run([], [accepted], texts=("UNUSED exception",))
    run([critical], [accepted], status="pending", expected=2, texts=("not decided",))
    run([critical], [accepted], scope={**accepted, "expires": "2999-01-01"}, expected=2, texts=("scope is absent",))
    run([critical], [{**accepted, "expires": date.today().isoformat()}], expected=2, texts=("expired",))
    run([unfixed], [{**accepted, "vulnerability": "CVE-0000-0002"}],
        texts=("APPROVED knowledge/decisions/DEC-999-test.md app/pom.xml: com.example:lib 1.0.0: CVE-0000-0002",))
    run([critical], [{**accepted, "expires": (date.today() + timedelta(days=91)).isoformat()}], expected=2,
        texts=("must expire within 90 days",))
    run([critical], [{**accepted, "installedVersion": "0.9.0"}], expected=1, texts=("BLOCKING", "UNUSED"))
    run([critical], [{**accepted, "decision": "knowledge/decisions/README.md"}], expected=2,
        texts=("Invalid decision path",))
    run([critical], [{key: value for key, value in accepted.items() if key != "expires"}], expected=2,
        texts=("exactly the string fields",))
    # Licenses (DEC-008 Q7).
    def license(package, name, category):
        return {"PkgName": package, "Name": name, "Category": category, "Severity": "CRITICAL"}

    agpl = license("com.itextpdf:kernel", "AGPL-3.0-only", "forbidden")
    dual = [license("ch.qos.logback:logback-classic", "EPL-1.0", "reciprocal"),
            license("ch.qos.logback:logback-classic", "LGPL-2.1-only", "restricted")]
    run([], licenses=[agpl], expected=1, texts=("BLOCKING app/pom.xml: com.itextpdf:kernel: forbidden or strong "
                                                "copyleft license AGPL-3.0-only", "forbidden 1"))
    classpath = [license("jakarta.mail:jakarta.mail-api", "EPL-2.0", "reciprocal"),
                 license("jakarta.mail:jakarta.mail-api", "GPL-2.0-with-classpath-exception", "restricted"),
                 license("com.example:plain", "GPL-2.0-with-classpath-exception", "restricted")]
    run([], licenses=dual + classpath, texts=("reciprocal 2", "restricted 3"), absent=("BLOCKING",))
    # Strong copyleft only fails (DEC-013 K33 Q4); offering another license passes.
    run([], licenses=[license("com.example:gpl", "GPL-3.0-only", "restricted")], expected=1,
        texts=("BLOCKING app/pom.xml: com.example:gpl: forbidden or strong copyleft license GPL-3.0-only",))
    run([], licenses=[license("com.example:gpl-or-mit", "GPL-2.0-or-later", "restricted"),
                      license("com.example:gpl-or-mit", "MIT", "notice")], absent=("BLOCKING",))
    run([], licenses=[license("com.example:either", "AGPL-3.0-only", "forbidden"),
                      license("com.example:either", "Apache-2.0", "notice")], absent=("BLOCKING",))
    license_accepted = {"target": "app/pom.xml", "package": "com.itextpdf:kernel", "license": "AGPL-3.0-only",
                        "decision": "knowledge/decisions/DEC-998-test.md",
                        "expires": (date.today() + timedelta(days=30)).isoformat()}
    run([], licenses=[agpl], license_entries=[license_accepted],
        texts=("APPROVED knowledge/decisions/DEC-998-test.md app/pom.xml: com.itextpdf:kernel",), absent=("BLOCKING",))
    run([], license_entries=[license_accepted], texts=("UNUSED license exception",))
    run([], licenses=[agpl], license_entries=[{**license_accepted, "expires": date.today().isoformat()}],
        expected=2, texts=("expired",))
    run([], licenses=[agpl], license_entries=[license_accepted], status="pending", expected=2, texts=("not decided",))
    run([], licenses=[agpl], license_entries=[{**license_accepted, "license": "GPL-3.0-only"}], expected=1,
        texts=("BLOCKING", "UNUSED license exception"))

    write(policy, "config/trivy/license-exceptions.json", "[]")
    write(policy, accepted["decision"], "# Example only\n```markdown\n- Status: decided\n```\n"
          f"- Status: pending\n```trivy-exception\n{json.dumps(accepted)}\n```\n")
    write(policy, "config/trivy/exceptions.json", json.dumps([accepted]))
    if gate_module.gate(report, policy, io.StringIO()) != 2:
        raise AssertionError("An example of decided status is not approval")


def scan(root, report):
    return subprocess.run([str(REPO / "scripts/check-dependencies.sh"), str(root)], text=True, capture_output=True,
                          env={**os.environ, "DEPENDENCIES_REPORT_FILE": str(report)})


with tempfile.TemporaryDirectory(prefix="kbi dependencies ") as temporary:
    base = Path(temporary)
    gate_cases(base)

    report = base / "trivy.json"
    empty = base / "empty"
    empty.mkdir()
    result = scan(empty, report)
    if result.returncode != 0 or "SKIP:" not in result.stdout:
        raise AssertionError(f"An empty tree must report an explicit skip\n{result.stdout}{result.stderr}")

    vulnerable = base / "vulnerable"
    write(vulnerable, "app/pom.xml", POM)
    result = scan(vulnerable, report)
    if result.returncode != 1 or "BLOCKING app/pom.xml: org.apache.logging.log4j:log4j-core 2.14.1: CVE-2021-44228" \
            not in result.stdout:
        raise AssertionError(f"CVE-2021-44228 must fail the gate\n{result.stdout}{result.stderr}")

    licensed = base / "licensed"
    write(licensed, "app/pom.xml", LICENSE_POM)
    result = scan(licensed, report)
    if result.returncode != 1 or "BLOCKING app/pom.xml: com.itextpdf:kernel: forbidden or strong copyleft license AGPL-3.0-only" \
            not in result.stdout or "logback-classic: forbidden" in result.stdout:
        raise AssertionError(f"The AGPL dependency must fail and Logback must pass\n{result.stdout}{result.stderr}")

print("Dependency checks passed: CRITICAL with or without a fix and HIGH with a fix block, HIGH without a fix and "
      "lower severities report only, exceptions expire within 90 days, exact decided unexpired exceptions (visible, unused reported), rejected pending/expired/"
      "out-of-scope/example approvals, forbidden-only and GPL-only licenses blocking while dual-licensed, LGPL, "
      "Classpath-exception and reciprocal ones report only, license exceptions, explicit skip, CVE-2021-44228 failing end to end, and an "
      "AGPL dependency failing while dual-licensed Logback passes end to end.")
