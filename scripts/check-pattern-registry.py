#!/usr/bin/env python3
"""Validate the pattern verification registry (config/patterns/registry.json).

Every pattern in knowledge/patterns/01-10 maps to its verification, or to why it is not yet
verified, and every relationship in knowledge/patterns/12-pattern-conflicts.md has a
machine-readable copy (knowledge/patterns/13-pattern-verification.md, DEC-005). Checks:
1. Coverage: every row of the pattern table in the How section of documents 01-10 is cited by
   exactly one entry; the id is <group>/<slug of the row>, with the group of the document.
2. State consistency, as for the standards registry: `enforced` has a gating verifier;
   `not-yet-applicable` says when it applies; `deferred` says what is undecided; `manual` names
   the review. `not-yet-applicable` and `deferred` name a trigger (config/follow-ups/triggers.json).
3. Reference integrity and CI wiring, shared with the other registries, and every pattern rule of
   the ArchUnit suite (PATTERN-*) is used by an entry.
4. Relationships: the same PAT ids, types and side names as the Markdown catalog; side patterns
   exist, and a side named exactly like a cataloged pattern lists it.

Usage: python3 scripts/check-pattern-registry.py [repository-root]
"""
import importlib.util
import json
from pathlib import Path
import re
import sys

STATES = {"enforced", "report-only", "not-yet-applicable", "deferred", "manual"}
COVERAGE = {"structural", "behavioral", "partial"}
REQUIRED = {"id", "pattern", "source", "coverage", "catalogRule", "candidateTools", "state", "verifiers"}
FIELDS = REQUIRED | {"trigger", "manualReview", "applicableWhen", "unverified"}
GROUPS = ["object-oriented", "application", "domain-driven-design", "persistence", "distributed-transaction",
          "messaging", "resilience", "caching", "microservice", "security-observability"]
RELATIONSHIP_TYPES = {"Mutually exclusive": "mutually-exclusive", "Conflicting": "conflicting",
                      "Conditional": "conditional", "Complementary": "complementary",
                      "Potentially redundant": "redundant"}
PATTERN_RULES = "tools/archunit/src/test/java/com/kbi/factory/architecture/PatternRules.java"


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(file))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


principles = load("check_principles", "check-principles.py")
architecture = load("check_architecture_registry", "check-architecture-registry.py")


def slug(name):
    return re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")


def knowledge_rows(repo):
    """{(document, first cell): group} for the pattern table in the How section of documents 01-10."""
    rows = {}
    for number, group in enumerate(GROUPS, 1):
        for doc in sorted((repo / "knowledge/patterns").glob(f"{number:02d}-*.md")):
            match = re.search(r"^## How\n(.*?)^## ", doc.read_text(encoding="utf-8"), re.S | re.M)
            if match:
                for row in architecture.table_rows(match.group(1)):
                    rows[(doc.relative_to(repo).as_posix(), row)] = group
    return rows


def catalog_relationships(repo):
    """{PAT id: (type, [side names])} from the relationship tables of 12-pattern-conflicts.md."""
    text = (repo / "knowledge/patterns/12-pattern-conflicts.md").read_text(encoding="utf-8")
    text = re.sub(r"```.*?```", "", text, flags=re.S)
    result = {}
    for heading, body in re.findall(r"^### (.+?)\n(.*?)(?=^#{2,3} |\Z)", text, re.S | re.M):
        kind = next((v for k, v in RELATIONSHIP_TYPES.items() if heading.startswith(k)), None)
        if kind is None:
            continue
        for line in body.splitlines():
            cells = [c.strip() for c in line.strip().strip("|").split("|")]
            if line.startswith("|") and re.fullmatch(r"PAT-\d{3}", cells[0]):
                result[cells[0]] = (kind, cells[1].split(" / "))
    return result


def relationship_errors(repo, relationships, ids_by_name):
    errors = []
    expected = catalog_relationships(repo)
    seen = set()
    for entry in relationships:
        label = entry.get("id", "<no id>")
        if label in seen:
            errors.append(f"{label}: duplicate relationship")
        seen.add(label)
        if label not in expected:
            errors.append(f"{label}: not in knowledge/patterns/12-pattern-conflicts.md")
            continue
        kind, names = expected[label]
        if entry.get("type") != kind:
            errors.append(f"{label}: type must be {kind}, as in the catalog")
        sides = entry.get("sides", [])
        if [side.get("name") for side in sides] != names:
            errors.append(f"{label}: sides must be {' / '.join(names)}, as in the catalog")
        for side in sides:
            for pattern in side.get("patterns", []):
                if pattern not in ids_by_name.values():
                    errors.append(f"{label}: unknown pattern {pattern!r}")
            named = ids_by_name.get(side.get("name"))
            if named and named not in side.get("patterns", []):
                errors.append(f"{label}: side {side['name']!r} must list the pattern {named}")
    for missing in sorted(set(expected) - seen):
        errors.append(f"Missing relationship {missing} from knowledge/patterns/12-pattern-conflicts.md")
    return errors


def validate(repo):
    errors = []
    path = repo / "config/patterns/registry.json"
    try:
        registry = json.loads(path.read_text(encoding="utf-8"))
        entries, relationships = registry["patterns"], registry["relationships"]
    except (OSError, ValueError, KeyError) as error:
        return [f"Unreadable registry {path}: {error}"]
    workflows = principles.workflow_text(repo)
    expected = knowledge_rows(repo)
    cited, ids, used_rules, ids_by_name = {}, set(), set(), {}

    for entry in entries:
        label = entry.get("id", "<no id>") if isinstance(entry, dict) else "<invalid entry>"
        if not isinstance(entry, dict) or not REQUIRED <= set(entry) or set(entry) - FIELDS:
            errors.append(f"{label}: needs {', '.join(sorted(REQUIRED))}, and only the fields "
                          + ", ".join(sorted(FIELDS)))
            continue
        if label in ids:
            errors.append(f"{label}: duplicate id")
        ids.add(label)
        source = entry["source"]
        key = (source.get("document"), source.get("row"))
        if key not in expected:
            errors.append(f"{label}: no pattern table row {key[1]!r} in the How section of {key[0]}")
        elif key in cited:
            errors.append(f"{label}: row {key[1]!r} of {key[0]} is already cited by {cited[key]}")
        else:
            cited[key] = label
            if label != f"{expected[key]}/{slug(key[1])}":
                errors.append(f"{label}: id must be {expected[key]}/{slug(key[1])}")
        if entry["pattern"] != source.get("row"):
            errors.append(f"{label}: pattern must repeat the cited row {source.get('row')!r}")
        ids_by_name[entry["pattern"]] = label
        if not entry["coverage"] or set(entry["coverage"]) - COVERAGE:
            errors.append(f"{label}: coverage is one or more of {', '.join(sorted(COVERAGE))}")
        state = entry["state"]
        if state not in STATES:
            errors.append(f"{label}: unknown state {state!r}")
        if state == "manual" and not entry.get("manualReview"):
            errors.append(f"{label}: manual needs manualReview")
        if state == "not-yet-applicable":
            if not entry.get("applicableWhen"):
                errors.append(f"{label}: not-yet-applicable needs applicableWhen")
            if entry["verifiers"]:
                errors.append(f"{label}: not-yet-applicable must not list verifiers")
        if state == "deferred" and not entry.get("unverified"):
            errors.append(f"{label}: deferred needs unverified: what is not decided")
        if state == "enforced" and not entry.get("unverified"):
            errors.append(f"{label}: enforced needs unverified: what the checks leave to tests or review")
        errors.extend(principles.verifier_errors(repo, label, state, entry["verifiers"], workflows))
        errors.extend(principles.trigger_errors(repo, label, state, entry.get("trigger")))
        used_rules |= {v.get("rule") for v in entry["verifiers"] if v.get("tool") == "archunit"}

    for document, row in sorted(set(expected) - set(cited)):
        errors.append(f"Missing registry entry for the pattern {row!r} in {document}")
    rules_file = repo / PATTERN_RULES
    defined = set(re.findall(r'"(PATTERN-[A-Z-]+)"', rules_file.read_text(encoding="utf-8"))) \
        if rules_file.is_file() else set()
    for rule in sorted(defined - used_rules):
        errors.append(f"ArchUnit pattern rule {rule} is not used by any registry entry")
    errors.extend(relationship_errors(repo, relationships, ids_by_name))
    return errors


def main(argv):
    repo = Path(argv[1]).resolve() if len(argv) > 1 else Path(__file__).resolve().parents[1]
    errors = validate(repo)
    if errors:
        print("\n".join(f"ERROR: {e}" for e in errors))
        return 1
    registry = json.loads((repo / "config/patterns/registry.json").read_text(encoding="utf-8"))
    entries, relationships = registry["patterns"], registry["relationships"]
    counts = {s: sum(e["state"] == s for e in entries) for s in sorted(STATES)}
    checked = sum(r["type"] != "complementary" and all(s["patterns"] for s in r["sides"]) for r in relationships)
    print(f"Pattern registry valid: {len(entries)} patterns; "
          + ", ".join(f"{s} {n}" for s, n in counts.items() if n)
          + f"; {len(relationships)} relationships, {checked} checked against service declarations")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
