#!/usr/bin/env python3
"""Verify scripts/check-architecture-registry.py: the real registry passes, a temporary copy of
the inputs it reads passes unchanged, and each kind of drift in that copy is caught."""
import copy
import json
from pathlib import Path
import shutil
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
# Only what the validator reads; never the root application sources or build output.
INPUTS = ("knowledge", "config", "scripts", ".github", "services", "tools/archunit/src",
          "tools/asyncapi-diff/package.json", "tools/graphql-diff/package.json")
IGNORE = shutil.ignore_patterns("__pycache__", "node_modules", "target", "build", ".mvn")


def run(root):
    result = subprocess.run(["python3", str(REPO / "scripts/check-architecture-registry.py"), str(root)],
                            text=True, capture_output=True)
    return result.returncode, result.stdout + result.stderr


status, output = run(REPO)
if status != 0:
    raise AssertionError(f"The repository registry must be valid:\n{output}")

with tempfile.TemporaryDirectory(prefix="kbi architecture registry ") as temporary:
    root = Path(temporary) / "repo"
    for name in INPUTS:
        source, target = REPO / name, root / name
        if source.is_dir():
            shutil.copytree(source, target, ignore=IGNORE)
        else:
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(source, target)
    status, output = run(root)
    if status != 0:
        raise AssertionError(f"The copied inputs must be valid:\n{output}")
    registry_file = root / "config/architecture/registry.json"
    original = json.loads(registry_file.read_text())

    def case(name, mutate, expected):
        registry = copy.deepcopy(original)
        mutate(registry)
        registry_file.write_text(json.dumps(registry))
        code, text = run(root)
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def find(registry, constraint_id):
        return next(e for e in registry["constraints"] if e["id"] == constraint_id)

    case("uncovered row", lambda r: r["constraints"].pop(1),
         "Missing registry entry for the constraint row '`domain`'")
    case("unknown row", lambda r: find(r, "ARCH-002")["sources"].append(
        {"document": "knowledge/architecture/01-code-architecture.md", "row": "`invented`"}),
         "no table row '`invented`'")
    case("unknown section", lambda r: find(r, "ARCH-009")["sources"][0].update(section="no-such-section"),
         "no section #no-such-section")
    case("source outside knowledge", lambda r: find(r, "ARCH-009")["sources"][0].update(document="README.md"),
         "is not a knowledge document")
    case("unknown ArchUnit rule", lambda r: find(r, "ARCH-009")["verifiers"][0].update(rule="ARCH-INVENTED"),
         "archunit rule 'ARCH-INVENTED' is not defined")
    case("unknown Enforcer rule", lambda r: find(r, "ARCH-012")["verifiers"][1].update(rule="bannedPlugins"),
         "maven-enforcer rule 'bannedPlugins' is not defined")
    case("unknown policy file", lambda r: find(r, "ARCH-013")["verifiers"][1].update(rule="invented.rego"),
         "conftest rule 'invented.rego' is not defined")
    case("enforced without gate", lambda r: [v.update(gate=False) for v in find(r, "ARCH-009")["verifiers"]],
         "enforced without a gating verifier")
    case("not-yet-applicable without trigger", lambda r: find(r, "ARCH-019").pop("applicableWhen"),
         "not-yet-applicable needs applicableWhen")
    case("manual without review",
         lambda r: (
             find(r, "ARCH-019").update(state="manual"),
             find(r, "ARCH-019").pop("trigger"),
             find(r, "ARCH-019").pop("manualReview"),
         ),
         "manual needs manualReview")
    case("unknown level", lambda r: find(r, "ARCH-009").update(level="L1"), "unknown level 'L1'")
    case("missing trigger", lambda r: find(r, "ARCH-019").pop("trigger"),
         "not-yet-applicable needs a trigger from config/follow-ups/triggers.json")
    case("duplicate id", lambda r: find(r, "ARCH-002").update(id="ARCH-001"), "ids are unique ARCH-NNN")

    registry_file.write_text(json.dumps(original))
    workflow = root / ".github/workflows/principle-verification.yml"
    workflow.write_text(workflow.read_text().replace("./scripts/check-policies.sh", "echo skipped"))
    code, text = run(root)
    if code != 1 or "gating check scripts/check-policies.sh is not run by any CI workflow" not in text:
        raise AssertionError(f"A gate missing from CI must fail:\n{text}")
    shutil.copy(REPO / ".github/workflows/principle-verification.yml", workflow)

    knowledge = root / "knowledge/architecture/04-data-architecture.md"
    knowledge.write_text(knowledge.read_text().replace(
        "| CRUD |", "| Append-only ledger | Financial history | Immutable entries |\n| CRUD |"))
    code, text = run(root)
    if code != 1 or "Missing registry entry for the constraint row 'Append-only ledger'" not in text:
        raise AssertionError(f"A new knowledge constraint without an entry must fail:\n{text}")

    shutil.copy(REPO / "knowledge/architecture/04-data-architecture.md", knowledge)

    # The architecture test registry (config/architecture/tests.json, DEC-006).
    tests_file = root / "config/architecture/tests.json"
    tests = json.loads(tests_file.read_text())

    def test_case(name, mutate, expected):
        registry = copy.deepcopy(tests)
        mutate(registry)
        tests_file.write_text(json.dumps(registry))
        code, text = run(root)
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def rule(registry, rule_id):
        return next(e for e in registry["tests"] if e["id"] == rule_id)

    test_case("uncovered catalog rule", lambda r: r["tests"].remove(rule(r, "ARCH-TX-004")),
              "Missing architecture test registry entry for ARCH-TX-004")
    test_case("unknown catalog rule", lambda r: rule(r, "ARCH-TX-004").update(id="ARCH-TX-099"),
              "ARCH-TX-099: not a rule of knowledge/architecture/06-architecture-tests.md")
    test_case("rule text drift", lambda r: rule(r, "ARCH-TX-004").update(rule="Avoid self-invocation."),
              "ARCH-TX-004: rule and category must be")
    test_case("duplicate entry", lambda r: r["tests"].append(copy.deepcopy(rule(r, "ARCH-TX-004"))),
              "ARCH-TX-004: duplicate entry")
    test_case("unknown component rule", lambda r: rule(r, "ARCH-TX-004")["verifiers"][0].update(rule="ARCH-TX"),
              "archunit rule 'ARCH-TX' is not defined")
    test_case("component rule unused", lambda r: [e.update(state="deferred", verifiers=[], trigger="decision")
                                                  for e in r["tests"] if e["id"] in ("ARCH-TX-001", "ARCH-TX-003",
                                                                                     "ARCH-TX-004", "ARCH-TX-006")],
              "ArchUnit rule ARCH-TRANSACTIONS is not used by any architecture test registry entry")
    test_case("enforced without unverified", lambda r: rule(r, "ARCH-TX-004").pop("unverified"),
              "ARCH-TX-004: enforced needs unverified")
    test_case("deferred without trigger", lambda r: rule(r, "ARCH-NAME-006").pop("trigger"),
              "ARCH-NAME-006: deferred needs a trigger")
    test_case("not-yet-applicable with verifiers", lambda r: rule(r, "ARCH-MS-006")["verifiers"].extend(
        rule(r, "ARCH-TX-004")["verifiers"]), "ARCH-MS-006: not-yet-applicable must not list verifiers")
    test_case("manual without review", lambda r: rule(r, "ARCH-PKG-003").pop("manualReview"),
              "ARCH-PKG-003: manual needs manualReview")
    tests_file.write_text(json.dumps(tests))

    catalog = root / "knowledge/architecture/06-architecture-tests.md"
    catalog.write_text(catalog.read_text().replace(
        "| ARCH-TX-006 |", "| ARCH-TX-007 | Read-only transactions for queries. |\n| ARCH-TX-006 |"))
    code, text = run(root)
    if code != 1 or "Missing architecture test registry entry for ARCH-TX-007" not in text:
        raise AssertionError(f"A new catalog rule without an entry must fail:\n{text}")

print("Architecture registry checks passed: the real registry, uncovered and unknown rows and sections, sources "
      "outside knowledge, unknown ArchUnit/Enforcer/policy rules, state mismatches, levels, triggers, duplicate ids, gates "
      "outside CI, new knowledge constraints, and for the architecture test catalog: uncovered, unknown, drifted and "
      "duplicate rules, unknown and unused component rules, state mismatches, and new catalog rules.")
