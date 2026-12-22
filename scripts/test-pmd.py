#!/usr/bin/env python3
"""Exercise the actual runner and pinned rules against temporary Java sources."""
import os
from datetime import date, timedelta
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET


REPO = Path(__file__).resolve().parents[1]


def write(root, path, content):
    target = root / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, encoding="utf-8")


def check(root, expected_status, expected_rules=()):
    report = root / "report.txt"
    result = subprocess.run(
        [str(REPO / "scripts/check-structure.sh"), str(root)],
        cwd=root,  # The runner must also work outside the repository root.
        env={**os.environ, "PMD_REPORT_FILE": str(report)},
        text=True, capture_output=True,
    )
    if result.returncode != expected_status:
        raise AssertionError(f"Expected {expected_status}, got {result.returncode}\n"
                             f"{result.stdout}\n{result.stderr}")
    content = report.read_text(encoding="utf-8")
    for rule in expected_rules:
        if f"\t{rule}:" not in content:
            raise AssertionError(f"Missing {rule} finding:\n{content}")
    return content


with tempfile.TemporaryDirectory(prefix="kbi pmd ") as temporary:
    base = Path(temporary)
    empty = base / "empty"
    empty.mkdir()
    if "SKIP:" not in check(empty, 0):
        raise AssertionError("An empty services tree must report an explicit skip")

    clean = base / "clean"
    write(clean, "app/module/src/main/java/Price.java",
          "class Price { int total(int quantity, int unitPrice) {"
          " return quantity * unitPrice; } }")
    for ignored in ("app/src/test/java/Invalid.java",
                    "app/target/generated/src/main/java/Invalid.java",
                    "app/build/generated/src/main/java/Invalid.java"):
        write(clean, ignored, "invalid Java on purpose")
    if check(clean, 0).strip():
        raise AssertionError("Clean production code must produce no findings")

    violations = base / "violations"
    methods = "\n".join(
        f"int operation{i}(ForeignData data) {{ int result = 0; "
        + " ".join(f"if (data.f{j} > 0) result++;" for j in range(6))
        + " return result; }" for i in range(11)
    )
    fields = "\n".join(f"int field{i};" for i in range(16))
    parameters = ", ".join(f"int p{i}" for i in range(10))
    statements = "\n".join("value++;" for _ in range(60))
    foreign_fields = " ".join(f"int f{i};" for i in range(6))
    write(violations, "app/src/main/java/Overloaded.java",
          f"class Overloaded {{ {fields}\n{methods}\n"
          f"void manyParameters({parameters}) {{ }}\n"
          f"int longMethod() {{ int value = 0; {statements} return value; }} }}\n"
          f"class ForeignData {{ {foreign_fields} }}")
    check(violations, 4, ("GodClass", "TooManyFields", "TooManyMethods",
                          "ExcessiveParameterList", "NcssCount"))

    # Code implementation principles (config/pmd/principles.xml).
    principles = base / "principles"
    branches = " ".join(f"if (a > {i}) {{ if (b > {i}) {{ total++; }} }}" for i in range(8))
    write(principles, "app/src/main/java/Tangled.java",
          "import java.io.FileInputStream;\n"
          "class Tangled {\n"
          "  private int neverRead;\n"
          "  private void neverCalled() { }\n"
          f"  int tangled(int a, int b) {{ int total = 0; {branches} return total; }}\n"
          # PMD's default checks unused parameters of private methods only.
          "  private int ignores(int used, int extra) { int scratch = 1; return used; }\n"
          "  int delegates() { return ignores(1, 2); }\n"
          "  int leaks(String path) throws Exception { FileInputStream in = new FileInputStream(path); return in.read(); }\n"
          "}")
    check(principles, 4, ("CognitiveComplexity", "CyclomaticComplexity", "UnusedPrivateField",
                          "UnusedPrivateMethod", "UnusedLocalVariable", "UnusedFormalParameter",
                          "CloseResource"))

    # Exception-handling conventions (config/pmd/standards.xml, DEC-004 Q6).
    handling = base / "exception-handling"
    write(handling, "app/src/main/java/Handling.java",
          "class Handling {\n"
          "  void swallow(Runnable r) { try { r.run(); } catch (IllegalStateException e) { } }\n"
          "  void lose(Runnable r) { try { r.run(); } catch (IllegalStateException e) { e.getMessage(); } }\n"
          "  void wrap(Runnable r) { try { r.run(); } catch (IllegalStateException e) {"
          " throw new IllegalArgumentException(\"failed\"); } }\n"
          "  void print(Runnable r) { try { r.run(); } catch (IllegalStateException e) {"
          " e.printStackTrace(); throw e; } }\n"
          "  void all(Runnable r) { try { r.run(); } catch (Throwable t) { throw new IllegalStateException(t); } }\n"
          "  void npe(Runnable r) { try { r.run(); } catch (NullPointerException e) {"
          " throw new IllegalStateException(e); } }\n"
          "  void finallyThrows(Runnable r) { try { r.run(); } finally { throw new IllegalStateException(\"x\"); } }\n"
          "  int finallyReturns(Runnable r) { try { r.run(); } finally { return 1; } }\n"
          "  void raw() { throw new RuntimeException(\"raw\"); }\n"
          "  void nullPointer() { throw new NullPointerException(\"npe\"); }\n"
          "}")
    check(handling, 4, ("EmptyCatchBlock", "AvoidLosingExceptionInformation", "PreserveStackTrace",
                        "AvoidPrintStackTrace", "AvoidCatchingThrowable", "AvoidCatchingNPE",
                        "DoNotThrowExceptionInFinally", "ReturnFromFinallyBlock",
                        "AvoidThrowingRawExceptionTypes", "AvoidThrowingNullPointerException"))
    handled = base / "exception-handled"
    write(handled, "app/src/main/java/Handled.java",
          "class Handled {\n"
          "  void wrap(Runnable r) { try { r.run(); } catch (IllegalStateException e) {"
          " throw new IllegalArgumentException(\"failed\", e); } }\n"
          # Catching Exception at a top-level boundary is allowed (AvoidCatchingGenericException is not adopted).
          "  boolean boundary(Runnable r) { try { r.run(); return true; } catch (Exception e) {"
          " throw new IllegalStateException(\"listener failed\", e); } }\n"
          "}")
    if check(handled, 0).strip():
        raise AssertionError("Exceptions that are wrapped with their cause must produce no findings")

    # DRY: CPD duplication is report-only (no decided threshold).
    duplicated = base / "duplicated"
    body = " ".join(f"total += values[{i}] * {i + 1};" for i in range(30))
    for name in ("First", "Second"):
        write(duplicated, f"app/src/main/java/{name}.java",
              f"class {name} {{ int score(int[] values) {{ int total = 0; {body} return total; }} }}")
    result = subprocess.run([str(REPO / "scripts/check-duplication.sh"), str(duplicated)], text=True,
                            capture_output=True, env={**os.environ, "CPD_REPORT_FILE": str(base / "cpd.txt")})
    if result.returncode != 0 or "Found a " not in result.stdout or "First.java" not in result.stdout:
        raise AssertionError(f"Duplication must be reported without failing:\n{result.stdout}{result.stderr}")

    malformed = base / "malformed"
    write(malformed, "app/src/main/java/Broken.java", "class Broken {")
    check(malformed, 5)

    methods = "\n".join(f"void operation{i}() {{ }}" for i in range(11))
    for name, annotation, marker in (
        ("blanket", '@SuppressWarnings("PMD")', ""),
        ("specific", '@SuppressWarnings("PMD.TooManyMethods")', ""),
        ("comment", "", "// NOPMD"),
    ):
        suppressed = base / name
        write(suppressed, "app/src/main/java/Wide.java",
              f"{annotation}\nclass Wide {{ {marker}\n{methods}\n}}")
        if "REJECTED INLINE SUPPRESSION" not in check(suppressed, 4):
            raise AssertionError("Suppressed findings must be visible and fail")

    # Use a temporary policy repository; never create real approvals in the workspace.
    policy = base / "policy"
    relative_source = "services/app/src/main/java/Wide.java"
    write(policy, relative_source, f"class Wide {{\n{methods}\n}}")
    check(policy, 4, ("TooManyMethods",))
    write(policy, "config/pmd/structure.xml", (REPO / "config/pmd/structure.xml").read_text())
    write(policy, "config/pmd/principles.xml", (REPO / "config/pmd/principles.xml").read_text())
    write(policy, "config/pmd/standards.xml", (REPO / "config/pmd/standards.xml").read_text())
    write(policy, "config/pmd/exceptions.json", "[]")
    spec = importlib.util.spec_from_file_location("pmd_report", REPO / "scripts/pmd-report.py")
    audit = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(audit)
    xml = policy / "report.xml"
    output = policy / "audited.txt"
    finding = ET.parse(xml).find(".//{*}violation")
    approval = {
        "file": relative_source, "rule": "TooManyMethods",
        "beginLine": int(finding.attrib["beginline"]), "endLine": int(finding.attrib["endline"]),
        "sha256": hashlib.sha256((policy / relative_source).read_bytes()).hexdigest(),
        "decision": "knowledge/decisions/DEC-999-test.md",
        "expires": (date.today() + timedelta(days=30)).isoformat(),
    }

    def policy_case(entry, decision_status, expected):
        write(policy, "config/pmd/exceptions.json", json.dumps([entry]))
        write(policy, entry["decision"], f"# Test-only decision\n- Status: {decision_status}\n"
              "```pmd-exception\n" + json.dumps(entry) + "\n```\n")
        actual = audit.render(xml, output, policy)
        if actual != expected:
            raise AssertionError(f"Expected audit status {expected}, got {actual}: {output.read_text()}")

    policy_case(approval, "decided", 0)
    if "APPROVED knowledge/decisions/DEC-999-test.md" not in output.read_text():
        raise AssertionError("Approved findings must remain visible")
    policy_case(approval, "pending", 5)
    with (policy / approval["decision"]).open("a") as decision:
        decision.write("\n```markdown\n- Status: decided\n```\n")
    if audit.render(xml, output, policy) != 5:
        raise AssertionError("An example of decided status is not approval")
    policy_case({**approval, "beginLine": approval["beginLine"] + 1,
                 "endLine": approval["endLine"] + 1}, "decided", 4)
    policy_case({**approval, "rule": "GodClass"}, "decided", 4)
    policy_case({**approval, "expires": date.today().isoformat()}, "decided", 5)
    policy_case(approval, "decided", 0)
    (policy / approval["decision"]).write_text("- Status: decided\nNo machine-readable scope.")
    if audit.render(xml, output, policy) != 5:
        raise AssertionError("Decision scope must match the exception")
    (policy / relative_source).write_text("// changed revision\n" + (policy / relative_source).read_text())
    policy_case(approval, "decided", 5)

print("PMD checks passed: structural, principle and exception-handling rules, report-only duplication, source scope, parse errors, inline suppression rejection, "
      "and exact/visible/decided/unexpired exception scopes and file revisions.")
