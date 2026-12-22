#!/usr/bin/env python3
"""Verify scripts/check-principles.py: the real registry passes, and each kind of drift in a
temporary copy of the repository is caught."""
import copy
import json
from pathlib import Path
import shutil
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
IGNORE = shutil.ignore_patterns(".git", ".cache", "build", "target", "node_modules", "src")


def run(root):
    result = subprocess.run(["python3", str(REPO / "scripts/check-principles.py"), str(root)],
                            text=True, capture_output=True)
    return result.returncode, result.stdout + result.stderr


status, output = run(REPO)
if status != 0:
    raise AssertionError(f"The repository registry must be valid:\n{output}")

with tempfile.TemporaryDirectory(prefix="kbi principles ") as temporary:
    root = Path(temporary) / "repo"
    shutil.copytree(REPO, root, ignore=IGNORE)
    registry_file = root / "config/principles/registry.json"
    original = json.loads(registry_file.read_text())

    def case(name, mutate, expected):
        registry = copy.deepcopy(original)
        mutate(registry)
        registry_file.write_text(json.dumps(registry))
        code, text = run(root)
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def find(registry, principle_id):
        return next(e for e in registry["principles"] if e["id"] == principle_id)

    case("missing entry", lambda r: r["principles"].pop(0), "Missing registry entry: SOLID")
    case("extra entry", lambda r: r["principles"].append({**r["principles"][0], "id": "x/y", "principle": "Invented"}),
         "Registry entry without a knowledge principle: Invented")
    case("unknown rule", lambda r: find(r, "fundamental-engineering/kiss")["verifiers"][0].update(rule="NoSuchRule"),
         "pmd rule 'NoSuchRule' is not defined")
    case("unknown tool", lambda r: find(r, "fundamental-engineering/kiss")["verifiers"][0].update(tool="spotbugs"),
         "unknown verifier tool 'spotbugs'")
    case("enforced without gate",
         lambda r: [v.update(gate=False) for v in find(r, "fundamental-engineering/kiss")["verifiers"]],
         "enforced without a gating verifier")
    case("report-only that gates", lambda r: find(r, "fundamental-engineering/dry")["verifiers"][0].update(gate=True),
         "report-only needs verifiers and none may gate")
    case("deferred with verifiers",
         lambda r: find(r, "software-factory/reusability")["verifiers"].append(
             find(r, "fundamental-engineering/kiss")["verifiers"][0]), "deferred must not list verifiers")
    # The error-prone verifier holds only while the template keeps Error Prone's checks on (DEC-013 K22).
    template = root / "config/maven/nullaway-compiler-plugin.xml"
    kept = template.read_text()
    template.write_text(kept.replace("-Xplugin:ErrorProne ", "-Xplugin:ErrorProne -XepDisableAllChecks "))
    case("error prone checks turned off", lambda r: None,
         "error-prone rule 'default-checks' is not defined in the repository configuration")
    template.write_text(kept)

    # The payload compatibility verifier holds only while the payload rules exist (DEC-011 Q2).
    payload = root / "tools/asyncapi-diff/payload.cjs"
    kept = payload.read_text()
    payload.write_text(kept.replace("function comparePayloads", "function compareNothing"))
    case("payload rules removed", lambda r: find(r, "fundamental-engineering/kiss")["verifiers"][0].update(
        tool="asyncapi-diff", rule="payload-compatibility"),
         "asyncapi-diff rule 'payload-compatibility' is not defined in the repository configuration")
    payload.write_text(kept)

    # The delivery verifier holds only while delivery and its self-test keep each step (DEC-013 K28 Q1).
    case("unknown delivery rule", lambda r: find(r, "devops-and-delivery/rollback-readiness")["verifiers"][0].update(
        rule="canary"), "delivery rule 'canary' is not defined")
    script = root / "scripts/deliver-local.py"
    kept = script.read_text()
    script.write_text(kept.replace('say(f"- roll back to {previous}', 'say(f"- stop instead of {previous}'))
    case("rollback removed from delivery", lambda r: None, "delivery rule 'rollback' is not defined")
    script.write_text(kept)

    case("missing check script", lambda r: find(r, "fundamental-engineering/kiss")["verifiers"][0].update(
        check="scripts/check-nothing.sh"), "check scripts/check-nothing.sh does not exist")

    case("missing trigger", lambda r: find(r, "software-factory/reusability").pop("trigger"),
         "deferred needs a trigger from config/follow-ups/triggers.json")
    case("unknown trigger", lambda r: find(r, "distributed-systems/distributed-transaction-management").update(trigger="someday"),
         "not-yet-applicable needs a trigger from config/follow-ups/triggers.json, not 'someday'")
    case("trigger on an enforced entry", lambda r: find(r, "fundamental-engineering/kiss").update(trigger="decision"),
         "only deferred and not-yet-applicable entries have a trigger")

    registry_file.write_text(json.dumps(original))
    workflow = root / ".github/workflows/principle-verification.yml"
    workflow.write_text(workflow.read_text().replace("./scripts/check-style.sh", "echo skipped"))
    code, text = run(root)
    if code != 1 or "gating check scripts/check-style.sh is not run by any CI workflow" not in text:
        raise AssertionError(f"A gate missing from CI must fail:\n{text}")

    knowledge = root / "knowledge/principles/03-code-implementation-principles.md"
    knowledge.write_text(knowledge.read_text().replace(
        "| Explicit Nullability |", "| Explicit Nullability |\n| Newly Added Principle | Something |"))
    workflow.write_text((REPO / ".github/workflows/principle-verification.yml").read_text())
    code, text = run(root)
    if code != 1 or "Missing registry entry: Newly Added Principle" not in text:
        raise AssertionError(f"A new knowledge principle without an entry must fail:\n{text}")

print("Principle registry checks passed: the real registry, and missing/extra entries, unknown rules and "
      "tools, delivery steps, state/gate mismatches, missing scripts, triggers, gates outside CI, and new knowledge principles.")
