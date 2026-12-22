#!/usr/bin/env python3
"""Validate the architecture fitness-function registry (config/architecture/registry.json).

Every mandatory architectural constraint has an executable fitness function or an explicitly
documented manual review (knowledge/architecture/05-architecture-verification.md). Checks:
1. Coverage: every row of every table in knowledge/architecture/01-04 is cited by at least one
   entry, so a constraint added to the knowledge cannot go unmapped.
2. Sources: every cited row or section exists in its knowledge document.
3. State consistency: `enforced` has a gating verifier, `report-only` has verifiers and none
   gate, `not-yet-applicable` says when it applies, `manual` names the review and lists no
   verifiers. Partial verification records what remains in `manualReview`.
4. Reference integrity and CI wiring, shared with the principle registry: every rule exists in
   its tool's configuration, every check exists, and every gating check runs in CI.
5. The architecture test registry (config/architecture/tests.json, DEC-006): every rule of the
   catalog in knowledge/architecture/06-architecture-tests.md has exactly one entry with the same
   text and category, states match their verifiers, and every ArchUnit rule ID of ComponentRules
   is used.

Usage: python3 scripts/check-architecture-registry.py [repository-root]
"""
import importlib.util
import json
from pathlib import Path
import re
import sys

STATES = {"enforced", "report-only", "not-yet-applicable", "manual"}
LEVELS = {"specification", "source", "build", "contract", "integration", "deployment", "runtime"}
FIELDS = {"id", "constraint", "sources", "level", "state", "trigger", "verifiers", "manualReview", "applicableWhen",
          "unverified"}

spec = importlib.util.spec_from_file_location("check_principles", Path(__file__).with_name("check-principles.py"))
principles = importlib.util.module_from_spec(spec)
spec.loader.exec_module(principles)


SEPARATOR = re.compile(r"\|(\s*:?-+:?\s*\|)+")


def table_rows(text):
    """First cells of the data rows of every Markdown table, outside code blocks."""
    rows, in_table = [], False
    lines = re.sub(r"```.*?```", "", text, flags=re.S).splitlines()
    for index, line in enumerate(lines):
        if SEPARATOR.fullmatch(line.strip()) and index > 0 and lines[index - 1].startswith("|"):
            in_table = True
        elif in_table and line.startswith("|"):
            rows.append(line.strip().strip("|").split("|")[0].strip())
        else:
            in_table = False
    return rows


def slug(heading):
    """GitHub-style heading anchor."""
    return re.sub(r"[^\w\- ]", "", heading.strip().lower()).replace(" ", "-")


def sections(text):
    text = re.sub(r"```.*?```", "", text, flags=re.S)
    return {slug(m.group(1)) for m in re.finditer(r"^#{1,6} (.+)$", text, re.M)}


def validate(repo):
    errors = []
    path = repo / "config/architecture/registry.json"
    try:
        entries = json.loads(path.read_text(encoding="utf-8"))["constraints"]
    except (OSError, ValueError, KeyError) as error:
        return [f"Unreadable registry {path}: {error}"]
    workflows = principles.workflow_text(repo)
    documents, cited, ids = {}, set(), set()

    def document(name):
        if name not in documents:
            file = (repo / name).resolve()
            ok = file.is_relative_to((repo / "knowledge").resolve()) and file.suffix == ".md" and file.is_file()
            text = file.read_text(encoding="utf-8") if ok else None
            documents[name] = (set(table_rows(text)), sections(text)) if ok else None
        return documents[name]

    for entry in entries:
        label = entry.get("id", "<no id>") if isinstance(entry, dict) else "<invalid entry>"
        if not isinstance(entry, dict) or not {"id", "constraint", "sources", "level", "state", "verifiers"} <= set(entry) \
                or set(entry) - FIELDS:
            errors.append(f"{label}: needs id, constraint, sources, level, state and verifiers, and only the fields "
                          + ", ".join(sorted(FIELDS)))
            continue
        if not re.fullmatch(r"ARCH-\d{3}", label) or label in ids:
            errors.append(f"{label}: ids are unique ARCH-NNN")
        ids.add(label)
        state = entry["state"]
        if state not in STATES:
            errors.append(f"{label}: unknown state {state!r}")
        if entry["level"] not in LEVELS:
            errors.append(f"{label}: unknown level {entry['level']!r}")
        if not entry["sources"]:
            errors.append(f"{label}: needs at least one knowledge source")
        for source in entry["sources"]:
            found = document(source.get("document", ""))
            if found is None:
                errors.append(f"{label}: source document {source.get('document')!r} is not a knowledge document")
            elif set(source) == {"document", "row"}:
                if source["row"] not in found[0]:
                    errors.append(f"{label}: no table row {source['row']!r} in {source['document']}")
                cited.add((source["document"], source["row"]))
            elif set(source) == {"document", "section"}:
                if source["section"] not in found[1]:
                    errors.append(f"{label}: no section #{source['section']} in {source['document']}")
            else:
                errors.append(f"{label}: a source is {{document, row}} or {{document, section}}")
        if state == "manual" and not entry.get("manualReview"):
            errors.append(f"{label}: manual needs manualReview")
        if state == "not-yet-applicable":
            if not entry.get("applicableWhen"):
                errors.append(f"{label}: not-yet-applicable needs applicableWhen")
            if any(v.get("gate") for v in entry["verifiers"]):
                errors.append(f"{label}: not-yet-applicable must not gate")
        errors.extend(principles.verifier_errors(repo, label, state, entry["verifiers"], workflows))
        errors.extend(principles.trigger_errors(repo, label, state, entry.get("trigger")))

    for doc in sorted((repo / "knowledge/architecture").glob("0[1-4]-*.md")):
        name = doc.relative_to(repo).as_posix()
        for row in table_rows(doc.read_text(encoding="utf-8")):
            if (name, row) not in cited:
                errors.append(f"Missing registry entry for the constraint row {row!r} in {name}")
    errors.extend(validate_tests(repo, workflows))
    return errors


TEST_STATES = {"enforced", "not-yet-applicable", "deferred", "manual"}
TEST_FIELDS = {"id", "rule", "category", "catalogTools", "state", "verifiers", "trigger", "applicableWhen",
               "unverified", "manualReview"}
TEST_CATALOG = "knowledge/architecture/06-architecture-tests.md"
COMPONENT_RULES = "tools/archunit/src/test/java/com/kbi/factory/architecture/ComponentRules.java"


def catalog_tests(repo):
    """{rule id: (rule text, category)} from the How section of the architecture test catalog."""
    file = repo / TEST_CATALOG
    if not file.is_file():
        return {}
    match = re.search(r"^## How\n(.*?)^## ", re.sub(r"```.*?```", "", file.read_text(encoding="utf-8"), flags=re.S),
                      re.S | re.M)
    rules = {}
    for heading, body in re.findall(r"^### (.+?)\n(.*?)(?=^### |\Z)", match.group(1) if match else "", re.S | re.M):
        for rule_id, text in re.findall(r"^\| (ARCH-[A-Z]+-\d{3}) \| (.+?) \|$", body, re.M):
            rules[rule_id] = (text, heading)
    return rules


def validate_tests(repo, workflows):
    errors = []
    path = repo / "config/architecture/tests.json"
    try:
        entries = json.loads(path.read_text(encoding="utf-8"))["tests"]
    except (OSError, ValueError, KeyError) as error:
        return [f"Unreadable registry {path}: {error}"]
    expected = catalog_tests(repo)
    seen, used = set(), set()
    for entry in entries:
        label = entry.get("id", "<no id>") if isinstance(entry, dict) else "<invalid entry>"
        if not isinstance(entry, dict) or not {"id", "rule", "category", "catalogTools", "state", "verifiers"} <= set(entry) \
                or set(entry) - TEST_FIELDS:
            errors.append(f"{label}: needs id, rule, category, catalogTools, state and verifiers, and only the fields "
                          + ", ".join(sorted(TEST_FIELDS)))
            continue
        if label in seen:
            errors.append(f"{label}: duplicate entry")
        seen.add(label)
        if label not in expected:
            errors.append(f"{label}: not a rule of {TEST_CATALOG}")
        elif (entry["rule"], entry["category"]) != expected[label]:
            errors.append(f"{label}: rule and category must be {expected[label][0]!r} in {expected[label][1]!r}, "
                          "as in the catalog")
        state = entry["state"]
        if state not in TEST_STATES:
            errors.append(f"{label}: unknown state {state!r}")
        if state == "enforced" and not entry.get("unverified"):
            errors.append(f"{label}: enforced needs unverified: what the checks leave to tests or review")
        if state == "manual" and not entry.get("manualReview"):
            errors.append(f"{label}: manual needs manualReview")
        if state == "not-yet-applicable":
            if not entry.get("applicableWhen"):
                errors.append(f"{label}: not-yet-applicable needs applicableWhen")
            if entry["verifiers"]:
                errors.append(f"{label}: not-yet-applicable must not list verifiers")
        if state == "deferred" and not entry.get("unverified"):
            errors.append(f"{label}: deferred needs unverified: what is not decided")
        errors.extend(principles.verifier_errors(repo, label, state, entry["verifiers"], workflows))
        errors.extend(principles.trigger_errors(repo, label, state, entry.get("trigger")))
        used |= {v.get("rule") for v in entry["verifiers"] if v.get("tool") == "archunit"}
    for missing in sorted(set(expected) - seen):
        errors.append(f"Missing architecture test registry entry for {missing} ({TEST_CATALOG})")
    rules_file = repo / COMPONENT_RULES
    defined = set(re.findall(r'"(ARCH-[A-Z]+(?:-[A-Z]+)*)"', rules_file.read_text(encoding="utf-8"))) \
        if rules_file.is_file() else set()
    for rule in sorted(defined - used):
        errors.append(f"ArchUnit rule {rule} is not used by any architecture test registry entry")
    return errors


def main(argv):
    repo = Path(argv[1]).resolve() if len(argv) > 1 else Path(__file__).resolve().parents[1]
    errors = validate(repo)
    if errors:
        print("\n".join(f"ERROR: {e}" for e in errors))
        return 1
    entries = json.loads((repo / "config/architecture/registry.json").read_text(encoding="utf-8"))["constraints"]
    counts = {s: sum(e["state"] == s for e in entries) for s in sorted(STATES)}
    tests = json.loads((repo / "config/architecture/tests.json").read_text(encoding="utf-8"))["tests"]
    test_counts = {s: sum(e["state"] == s for e in tests) for s in sorted(TEST_STATES)}
    print(f"Architecture registry valid: {len(entries)} constraints; "
          + ", ".join(f"{s} {n}" for s, n in counts.items() if n)
          + f"; {len(tests)} architecture tests; " + ", ".join(f"{s} {n}" for s, n in test_counts.items() if n))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
