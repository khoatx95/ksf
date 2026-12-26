#!/usr/bin/env python3
"""Verify scripts/check-pattern-registry.py: the real registry passes, a temporary copy of the
inputs it reads passes unchanged, and each kind of drift in that copy is caught."""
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
    result = subprocess.run(["python3", str(REPO / "scripts/check-pattern-registry.py"), str(root)],
                            text=True, capture_output=True)
    return result.returncode, result.stdout + result.stderr


status, output = run(REPO)
if status != 0:
    raise AssertionError(f"The repository registry must be valid:\n{output}")

with tempfile.TemporaryDirectory(prefix="kbi pattern registry ") as temporary:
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
    registry_file = root / "config/patterns/registry.json"
    original = json.loads(registry_file.read_text())

    def case(name, mutate, expected):
        registry = copy.deepcopy(original)
        mutate(registry)
        registry_file.write_text(json.dumps(registry))
        code, text = run(root)
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def find(registry, pattern_id):
        return next(e for e in registry["patterns"] if e["id"] == pattern_id)

    def relation(registry, relationship_id):
        return next(r for r in registry["relationships"] if r["id"] == relationship_id)

    def drop(registry, pattern_id):
        registry["patterns"].remove(find(registry, pattern_id))

    case("uncovered row", lambda r: drop(r, "caching/ttl-jitter"),
         "Missing registry entry for the pattern 'TTL Jitter' in knowledge/patterns/08-caching-patterns.md")
    case("unknown row", lambda r: find(r, "caching/ttl-jitter")["source"].update(row="Invented"),
         "no pattern table row 'Invented'")
    case("row cited twice", lambda r: find(r, "caching/ttl-jitter")["source"].update(row="Negative Caching"),
         "is already cited by")
    case("id not derived from group and row", lambda r: find(r, "caching/ttl-jitter").update(id="resilience/ttl-jitter"),
         "id must be caching/ttl-jitter")
    case("pattern differs from row", lambda r: find(r, "caching/ttl-jitter").update(pattern="TTL spread"),
         "pattern must repeat the cited row")
    case("unknown coverage", lambda r: find(r, "caching/ttl-jitter").update(coverage=["complete"]),
         "coverage is one or more of")
    case("unknown pattern rule", lambda r: find(r, "object-oriented/singleton")["verifiers"][0].update(
        rule="PATTERN-INVENTED"), "archunit rule 'PATTERN-INVENTED' is not defined")
    case("pattern rule unused", lambda r: find(r, "object-oriented/singleton").update(
        state="deferred", verifiers=[], trigger="pattern-adoption"),
         "ArchUnit pattern rule PATTERN-STATELESS-SINGLETON is not used by any registry entry")
    case("unknown Semgrep rule", lambda r: find(r, "application/data-mapper")["verifiers"][1].update(
        rule="kbi.java.mapstruct"), "semgrep rule 'kbi.java.mapstruct' is not defined")
    case("enforced without gate", lambda r: [v.update(gate=False) for v in find(r, "application/data-mapper")["verifiers"]],
         "enforced without a gating verifier")
    case("enforced without unverified", lambda r: find(r, "application/data-mapper").pop("unverified"),
         "enforced needs unverified")
    case("not-yet-applicable with verifiers", lambda r: find(r, "caching/ttl-jitter")["verifiers"].append(
        {"tool": "archunit", "rule": "PATTERN-STATELESS-SINGLETON", "gate": False, "check": "scripts/check-architecture.sh"}),
         "not-yet-applicable must not list verifiers")
    case("not-yet-applicable without applicableWhen", lambda r: find(r, "caching/ttl-jitter").pop("applicableWhen"),
         "not-yet-applicable needs applicableWhen")
    case("deferred without unverified", lambda r: find(r, "object-oriented/factory").pop("unverified"),
         "deferred needs unverified")
    case("missing trigger", lambda r: find(r, "object-oriented/factory").pop("trigger"),
         "deferred needs a trigger from config/follow-ups/triggers.json")
    case("duplicate id", lambda r: find(r, "caching/negative-caching").update(id="caching/ttl-jitter"), "duplicate id")
    case("relationship type", lambda r: relation(r, "PAT-016").update(type="complementary"),
         "PAT-016: type must be conditional")
    case("relationship sides", lambda r: relation(r, "PAT-016")["sides"].reverse(),
         "PAT-016: sides must be Retry / Circuit Breaker")
    case("relationship missing", lambda r: r["relationships"].remove(relation(r, "PAT-052")),
         "Missing relationship PAT-052")
    case("relationship unknown pattern", lambda r: relation(r, "PAT-016")["sides"][0].update(patterns=["resilience/retries"]),
         "PAT-016: unknown pattern 'resilience/retries'")
    case("relationship side unmapped", lambda r: relation(r, "PAT-016")["sides"][1].update(patterns=[]),
         "PAT-016: side 'Circuit Breaker' must list the pattern resilience/circuit-breaker")

    registry_file.write_text(json.dumps(original))
    workflow = root / ".github/workflows/architectural-responsibility.yml"
    workflow.write_text(workflow.read_text().replace("./scripts/check-architecture.sh", "echo skipped"))
    code, text = run(root)
    if code != 1 or "gating check scripts/check-architecture.sh is not run by any CI workflow" not in text:
        raise AssertionError(f"A gate missing from CI must fail:\n{text}")
    shutil.copy(REPO / ".github/workflows/architectural-responsibility.yml", workflow)

    knowledge = root / "knowledge/patterns/08-caching-patterns.md"
    knowledge.write_text(knowledge.read_text().replace(
        "| TTL Jitter |", "| Cache Warming | Load entries before traffic |\n| TTL Jitter |"))
    code, text = run(root)
    if code != 1 or "Missing registry entry for the pattern 'Cache Warming'" not in text:
        raise AssertionError(f"A new knowledge pattern without an entry must fail:\n{text}")
    shutil.copy(REPO / "knowledge/patterns/08-caching-patterns.md", knowledge)

    conflicts = root / "knowledge/patterns/12-pattern-conflicts.md"
    conflicts.write_text(conflicts.read_text().replace(
        "| PAT-052 |", "| PAT-053 | Cache-Aside / Write-Behind | Overlap | Question? |\n| PAT-052 |"))
    code, text = run(root)
    if code != 1 or "Missing relationship PAT-053" not in text:
        raise AssertionError(f"A new catalog relationship without a registry copy must fail:\n{text}")

print("Pattern registry checks passed: the real registry, uncovered, unknown and doubly cited rows, ids, coverage, "
      "unknown and unused ArchUnit pattern rules, unknown Semgrep rules, state mismatches, triggers, duplicate ids, "
      "relationship types, sides and patterns, gates outside CI, and new knowledge patterns and relationships.")
