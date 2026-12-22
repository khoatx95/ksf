#!/usr/bin/env python3
"""Validate the standards verification registry (config/standards/registry.json).

Every standard in knowledge/standards/01-12 maps to its verification, or to why it is not yet
verified (knowledge/standards/14-standards-verification.md). Checks:
1. Coverage: every row of the standards table in the How section of documents 01-12 is cited by
   exactly one entry, and every entry cites such a row; the id's group matches the document.
2. State consistency: `enforced` has a gating verifier; `report-only` has verifiers and none
   gate; `not-yet-applicable` says when it applies and has no verifiers; `deferred` says what is
   undecided and has no verifiers; `manual` names the review and has no verifiers.
   `not-yet-applicable` and `deferred` name a trigger (config/follow-ups/triggers.json).
3. Reference integrity and CI wiring, shared with the principle and architecture registries:
   every rule exists in its tool's configuration, every check exists, and every gating check runs
   in CI.
4. The integration test catalog (config/standards/integration-tests.json, DEC-007) and
   knowledge/standards/15-integration-tests.md list the same categories (names and tools), rules
   (ID, text, category and applicability) and capabilities; categories, rules and transaction
   rules reference known capabilities and rules; each rule's state and verifiers are consistent.
5. The security gate catalog (config/standards/security-gates.json, DEC-008) and
   knowledge/standards/16-security-gates.md list the same gates (name, blocking condition and
   state), added capabilities and rules (ID, text, expected result, applicability and equivalent
   rule, in the section of their group). Test rules name known capabilities and are checked by the
   evidence gate; static rules are not; equivalent and token rules exist; gate and rule states and
   verifiers are consistent.

Usage: python3 scripts/check-standards-registry.py [repository-root]
"""
import importlib.util
import json
from pathlib import Path
import re
import sys

STATES = {"enforced", "report-only", "not-yet-applicable", "deferred", "manual"}
COVERAGE = {"direct", "partial", "measurement"}
GATES = {"pull-request", "integration", "release", "runtime"}
REQUIRED = {"id", "standard", "source", "coverage", "gates", "catalogRule", "candidateTools", "state", "verifiers"}
FIELDS = REQUIRED | {"trigger", "manualReview", "applicableWhen", "unverified"}
GROUPS = {"CODE": "01", "ARCH": "02", "API": "03", "SEC": "04", "DB": "05", "MSG": "06", "OBS": "07", "TEST": "08",
          "REL": "09", "CFG": "10", "DEP": "11", "DOC": "12"}


def load(name, file):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(file))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


principles = load("check_principles", "check-principles.py")
architecture = load("check_architecture_registry", "check-architecture-registry.py")


def knowledge_rows(repo):
    """(document, first cell) of the standards table in the How section of documents 01-12."""
    rows = set()
    for doc in sorted((repo / "knowledge/standards").glob("[01][0-9]-*.md")):
        if not "01" <= doc.name[:2] <= "12":
            continue
        text = doc.read_text(encoding="utf-8")
        match = re.search(r"^## How\n(.*?)^## ", text, re.S | re.M)
        if match:
            rows |= {(doc.relative_to(repo).as_posix(), row) for row in architecture.table_rows(match.group(1))}
    return rows


INTEGRATION_DOC = "knowledge/standards/15-integration-tests.md"
INTEGRATION_REGISTRY = "config/standards/integration-tests.json"


def section(text, name):
    match = re.search(rf"^## {name}\n(.*?)(?=^## |\Z)", text, re.S | re.M)
    return match.group(1) if match else ""


def applies(rule):
    """The Applies cell the document shows for a registry rule."""
    text = "conditional" if rule["conditional"] else "always"
    if rule.get("requires"):
        text += " with " + ", ".join(f"`{c}`" for c in rule["requires"])
    return text + ("; partial assurance" if rule["assurance"] == "partial" else "")


def integration_catalog(repo):
    """(categories {id: (name, tools)}, rules [(id, rule, category, applies)], capabilities) of the document."""
    text = (repo / INTEGRATION_DOC).read_text(encoding="utf-8")
    how = section(text, "How")
    categories, rules = {}, []
    for block in re.split(r"^### ", how, flags=re.M)[1:]:
        heading = re.match(r"(IT-\d{2}) (.+)", block)
        if not heading:
            continue
        tools = re.search(r"^Catalog tools: (.+?)\. Required by:", block, re.M)
        categories[heading.group(1)] = (heading.group(2).strip(),
                                        [t.strip() for t in tools.group(1).split(",")] if tools else None)
        for line in block.splitlines():
            cells = [c.strip() for c in line.strip().strip("|").split("|")]
            if line.startswith("|") and len(cells) == 3 and re.fullmatch(r"[A-Z]+-\d{3}", cells[0]):
                rules.append((cells[0], cells[1], heading.group(1), cells[2]))
    capabilities = {row.strip("`") for row in architecture.table_rows(section(text, "When"))}
    return categories, rules, capabilities


def validate_integration(repo, workflows):
    errors = []
    try:
        catalog = json.loads((repo / INTEGRATION_REGISTRY).read_text(encoding="utf-8"))
        categories, rows, capabilities = integration_catalog(repo)
    except (OSError, ValueError, KeyError) as error:
        return [f"Unreadable integration test catalog: {error}"]
    known_capabilities = set(catalog.get("capabilities", {}))
    if capabilities != known_capabilities:
        errors.append(f"{INTEGRATION_DOC}: capability table {sorted(capabilities)} differs from "
                      f"{INTEGRATION_REGISTRY} {sorted(known_capabilities)}")
    registry_categories = {}
    for category in catalog.get("categories", []):
        label = category.get("id")
        if label in registry_categories:
            errors.append(f"{label}: duplicate category")
        registry_categories[label] = category
        documented = categories.get(label)
        if documented is None:
            errors.append(f"{label}: no category section '### {label} ...' in the How section of {INTEGRATION_DOC}")
        elif documented != (category.get("name"), category.get("tools")):
            errors.append(f"{label}: name and catalog tools differ from {INTEGRATION_DOC}: {documented}")
        for capability in category.get("capabilities", []):
            if capability not in known_capabilities:
                errors.append(f"{label}: unknown capability {capability!r}")
        if not category.get("capabilities") and not category.get("baseline"):
            errors.append(f"{label}: no capability requires it and it is not a baseline category")
    for label in sorted(set(categories) - set(registry_categories)):
        errors.append(f"{INTEGRATION_DOC}: category {label} is not in {INTEGRATION_REGISTRY}")

    documented = {row[0]: row for row in rows}
    if len(documented) != len(rows):
        errors.append(f"{INTEGRATION_DOC}: duplicate rule rows")
    ids = set()
    for rule in catalog.get("rules", []):
        label = rule.get("id", "<no id>")
        if label in ids:
            errors.append(f"{label}: duplicate rule")
        ids.add(label)
        if rule.get("category") not in registry_categories:
            errors.append(f"{label}: unknown category {rule.get('category')!r}")
        for capability in rule.get("requires", []):
            if capability not in known_capabilities:
                errors.append(f"{label}: requires unknown capability {capability!r}")
        row = documented.get(label)
        if row is None:
            errors.append(f"{label}: no rule row in {INTEGRATION_DOC}")
        elif (row[1], row[2], row[3]) != (rule.get("rule"), rule.get("category"), applies(rule)):
            errors.append(f"{label}: rule text, category or applicability differs from {INTEGRATION_DOC}: "
                          f"{row[1:]!r}")
        state = rule.get("state")
        if state not in STATES:
            errors.append(f"{label}: unknown state {state!r}")
        if state == "not-yet-applicable" and not rule.get("applicableWhen"):
            errors.append(f"{label}: not-yet-applicable needs applicableWhen")
        if state == "deferred" and not rule.get("unverified"):
            errors.append(f"{label}: deferred needs unverified: what is not decided")
        if state == "manual" and not rule.get("manualReview"):
            errors.append(f"{label}: manual needs manualReview")
        if state in ("not-yet-applicable", "deferred", "manual") and rule.get("verifiers"):
            errors.append(f"{label}: {state} must not list verifiers")
        errors.extend(principles.verifier_errors(repo, label, state, rule.get("verifiers", []), workflows))
        errors.extend(principles.trigger_errors(repo, label, state, rule.get("trigger")))
    for label in sorted(set(documented) - ids):
        errors.append(f"{INTEGRATION_DOC}: rule {label} is not in {INTEGRATION_REGISTRY}")
    for label in catalog.get("transactionRules", []):
        if label not in ids:
            errors.append(f"transactionRules: unknown rule {label}")
    for label in registry_categories:
        if not any(r.get("category") == label for r in catalog.get("rules", [])):
            errors.append(f"{label}: category without rules")
    return errors


SECURITY_DOC = "knowledge/standards/16-security-gates.md"
SECURITY_REGISTRY = "config/standards/security-gates.json"
EVIDENCE_TOOL = "integration-evidence"
ASVS_MATRIX = "config/standards/asvs.json"
ASVS_STATUSES = {"checked", "manual", "gap", "not-applicable"}
ASVS_ID = re.compile(r"^V[0-9]+\.[0-9]+\.[0-9]+$")
ASVS_COUNT = 253  # Level 1 and 2 requirements of ASVS 5.0.0


def security_applies(rule):
    """The Applies cell the document shows for a security registry rule."""
    if rule.get("kind") == "static":
        return "always (static)"
    text = ("conditional" if rule.get("conditional") else "always") + " with " + \
        " or ".join(f"`{c}`" for c in rule.get("capabilities", []))
    if rule.get("requires"):
        text += " and " + ", ".join(f"`{c}`" for c in rule["requires"])
    return text


def security_catalog(repo):
    """(gates {id: (name, blocking, state)}, rules {id: (rule, expected, applies, sameAs, section)},
    capabilities, duplicate rule IDs) of the document."""
    text = (repo / SECURITY_DOC).read_text(encoding="utf-8")
    how = section(text, "How")
    gates, rules, duplicates = {}, {}, []
    for block in re.split(r"^### ", how, flags=re.M)[1:]:
        heading = block.split("\n", 1)[0].strip()
        for line in block.splitlines():
            if not line.startswith("|"):
                continue
            cells = [c.strip().replace("\\|", "|") for c in re.split(r"(?<!\\)\|", line.strip().strip("|"))]
            if heading == "Gates" and len(cells) == 5 and re.fullmatch(r"SEC-\d{2}", cells[0]):
                gates[cells[0]] = (cells[1], cells[2], cells[4])
            elif len(cells) == 5 and re.fullmatch(r"[A-Z]+(?:-[A-Z]+)*-\d{2}", cells[0]):
                if cells[0] in rules:
                    duplicates.append(cells[0])
                rules[cells[0]] = (cells[1], cells[2], cells[3], None if cells[4] == "—" else cells[4],
                                   heading.split(" ", 1)[0])
    capabilities = {row.strip("`") for row in architecture.table_rows(section(text, "When"))}
    return gates, rules, capabilities, duplicates


def state_errors(repo, label, entry, workflows):
    errors = []
    state = entry.get("state")
    if state not in STATES:
        errors.append(f"{label}: unknown state {state!r}")
    if state == "enforced" and not any(v.get("gate") for v in entry.get("verifiers", [])):
        errors.append(f"{label}: enforced needs a gating verifier")
    if state == "not-yet-applicable" and not entry.get("applicableWhen"):
        errors.append(f"{label}: not-yet-applicable needs applicableWhen")
    if state == "deferred" and not entry.get("unverified"):
        errors.append(f"{label}: deferred needs unverified: what is not decided")
    if state == "manual" and not entry.get("manualReview"):
        errors.append(f"{label}: manual needs manualReview")
    if state in ("not-yet-applicable", "deferred", "manual") and entry.get("verifiers"):
        errors.append(f"{label}: {state} must not list verifiers")
    errors.extend(principles.verifier_errors(repo, label, state, entry.get("verifiers", []), workflows))
    errors.extend(principles.trigger_errors(repo, label, state, entry.get("trigger")))
    return errors


def validate_security(repo, workflows):
    errors = []
    try:
        catalog = json.loads((repo / SECURITY_REGISTRY).read_text(encoding="utf-8"))
        integration = json.loads((repo / INTEGRATION_REGISTRY).read_text(encoding="utf-8"))
        gates, rows, capabilities, duplicates = security_catalog(repo)
    except (OSError, ValueError, KeyError) as error:
        return [f"Unreadable security gate catalog: {error}"]
    added = set(catalog.get("capabilities", {}))
    if capabilities != added:
        errors.append(f"{SECURITY_DOC}: capability table {sorted(capabilities)} differs from "
                      f"{SECURITY_REGISTRY} {sorted(added)}")
    for name in sorted(added & set(integration.get("capabilities", {}))):
        errors.append(f"capability {name!r} is defined in both {SECURITY_REGISTRY} and {INTEGRATION_REGISTRY}")
    known_capabilities = added | set(integration.get("capabilities", {}))
    for label in duplicates:
        errors.append(f"{SECURITY_DOC}: duplicate rule row {label}")

    registry_gates = {}
    for gate in catalog.get("gates", []):
        label = gate.get("id", "<no id>")
        if label in registry_gates:
            errors.append(f"{label}: duplicate gate")
        registry_gates[label] = gate
        documented = gates.get(label)
        if documented is None:
            errors.append(f"{label}: no row in the Gates table of {SECURITY_DOC}")
        elif documented != (gate.get("name"), gate.get("blocking"), gate.get("state")):
            errors.append(f"{label}: name, blocking condition and state differ from {SECURITY_DOC}: {documented}")
        errors.extend(state_errors(repo, label, gate, workflows))
    for label in sorted(set(gates) - set(registry_gates)):
        errors.append(f"{SECURITY_DOC}: gate {label} is not in {SECURITY_REGISTRY}")

    integration_ids = {r.get("id") for r in integration.get("rules", [])}
    kinds = {r.get("id"): r.get("kind") for r in catalog.get("rules", [])}
    ids = set()
    for rule in catalog.get("rules", []):
        label = rule.get("id", "<no id>")
        if label in ids:
            errors.append(f"{label}: duplicate rule")
        ids.add(label)
        if label in integration_ids:
            errors.append(f"{label}: also an integration test rule ID")
        if rule.get("gate") not in registry_gates:
            errors.append(f"{label}: unknown gate {rule.get('gate')!r}")
        row = rows.get(label)
        expected = (rule.get("rule"), rule.get("expected"), security_applies(rule), rule.get("sameAs"),
                    label.rsplit("-", 1)[0])
        if row is None:
            errors.append(f"{label}: no rule row in {SECURITY_DOC}")
        elif row != expected:
            errors.append(f"{label}: rule, expected result, applicability, equivalent rule or section differ from "
                          f"{SECURITY_DOC}: {row!r}")
        tools = {v.get("tool") for v in rule.get("verifiers", [])}
        if rule.get("kind") == "test":
            for capability in rule.get("capabilities", []) + rule.get("requires", []):
                if capability not in known_capabilities:
                    errors.append(f"{label}: unknown capability {capability!r}")
            if rule.get("state") == "enforced" and EVIDENCE_TOOL not in tools:
                errors.append(f"{label}: an enforced test rule needs the {EVIDENCE_TOOL} verifier")
        elif EVIDENCE_TOOL in tools:
            errors.append(f"{label}: a static rule is not checked by the evidence gate")
        same = rule.get("sameAs")
        if same is not None and (same == label or (same not in integration_ids and kinds.get(same) != "test")):
            errors.append(f"{label}: sameAs must name another test rule, not {same}")
        errors.extend(state_errors(repo, label, rule, workflows))
    for label in sorted(set(rows) - ids):
        errors.append(f"{SECURITY_DOC}: rule {label} is not in {SECURITY_REGISTRY}")
    for label in catalog.get("tokenRules", []):
        if label not in integration_ids and kinds.get(label) != "test":
            errors.append(f"tokenRules: {label} is not a test rule")
    return errors


def validate(repo):
    errors = []
    path = repo / "config/standards/registry.json"
    try:
        entries = json.loads(path.read_text(encoding="utf-8"))["standards"]
    except (OSError, ValueError, KeyError) as error:
        return [f"Unreadable registry {path}: {error}"]
    workflows = principles.workflow_text(repo)
    expected = knowledge_rows(repo)
    cited, ids = {}, set()

    for entry in entries:
        label = entry.get("id", "<no id>") if isinstance(entry, dict) else "<invalid entry>"
        if not isinstance(entry, dict) or not REQUIRED <= set(entry) or set(entry) - FIELDS:
            errors.append(f"{label}: needs {', '.join(sorted(REQUIRED))}, and only the fields "
                          + ", ".join(sorted(FIELDS)))
            continue
        match = re.fullmatch(r"STD-([A-Z]+)-\d{2}", label)
        if not match or match.group(1) not in GROUPS or label in ids:
            errors.append(f"{label}: ids are unique STD-<GROUP>-NN with a group of {', '.join(GROUPS)}")
        ids.add(label)
        source = entry["source"]
        key = (source.get("document"), source.get("row"))
        if key not in expected:
            errors.append(f"{label}: no standards table row {key[1]!r} in the How section of {key[0]}")
        elif key in cited:
            errors.append(f"{label}: row {key[1]!r} of {key[0]} is already cited by {cited[key]}")
        else:
            cited[key] = label
        if match and match.group(1) in GROUPS and not str(key[0]).startswith(
                f"knowledge/standards/{GROUPS[match.group(1)]}-"):
            errors.append(f"{label}: group {match.group(1)} belongs to knowledge/standards/{GROUPS[match.group(1)]}-*.md")
        if entry["standard"] != source.get("row"):
            errors.append(f"{label}: standard must repeat the cited row {source.get('row')!r}")
        if entry["coverage"] not in COVERAGE:
            errors.append(f"{label}: unknown coverage {entry['coverage']!r}")
        if not entry["gates"] or set(entry["gates"]) - GATES:
            errors.append(f"{label}: gates are one or more of {', '.join(sorted(GATES))}")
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
        errors.extend(principles.verifier_errors(repo, label, state, entry["verifiers"], workflows))
        errors.extend(principles.trigger_errors(repo, label, state, entry.get("trigger")))

    for document, row in sorted(expected - set(cited)):
        errors.append(f"Missing registry entry for the standard {row!r} in {document}")
    errors.extend(validate_integration(repo, workflows))
    errors.extend(validate_security(repo, workflows))
    errors.extend(validate_asvs(repo))
    return errors


def known_rule_ids(repo):
    """Rule IDs a requirement matrix may cite: integration and security catalog rules and gates,
    Semgrep rules and ArchUnit rule IDs."""
    ids = set()
    integration = json.loads((repo / INTEGRATION_REGISTRY).read_text(encoding="utf-8"))
    ids |= {r["id"] for r in integration["rules"]}
    security = json.loads((repo / SECURITY_REGISTRY).read_text(encoding="utf-8"))
    ids |= {r["id"] for r in security["rules"]} | {g["id"] for g in security["gates"]}
    for rules in sorted((repo / "config/semgrep/rules").glob("*.yaml")):
        ids |= set(re.findall(r"^\s*- id: (kbi\.[\w.-]+)", rules.read_text(encoding="utf-8"), re.M))
    for source in sorted((repo / "tools/archunit/src/test/java").rglob("*.java")):
        ids |= set(re.findall(r'"((?:ARCH|CODE|PATTERN)-[A-Z-]+)"', source.read_text(encoding="utf-8")))
    return ids


def validate_asvs(repo):
    """The OWASP ASVS matrix (DEC-013 K11 Q12): every Level 1 and 2 requirement exactly once, a known
    status, rules that exist or service tests (evidence) for checked requirements, and a note.
    Evidence names a service's test file for a requirement no catalog rule covers."""
    path = repo / ASVS_MATRIX
    try:
        matrix = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        return [f"Unreadable {ASVS_MATRIX}: {error}"]
    errors, seen = [], set()
    known = known_rule_ids(repo)
    for entry in matrix.get("requirements", []):
        ident = entry.get("id", "")
        label = f"{ASVS_MATRIX} {ident}"
        if not ASVS_ID.match(ident):
            errors.append(f"{label}: invalid requirement id")
        if ident in seen:
            errors.append(f"{label}: duplicate requirement")
        seen.add(ident)
        if entry.get("level") not in (1, 2):
            errors.append(f"{label}: level must be 1 or 2")
        status = entry.get("status")
        if status not in ASVS_STATUSES:
            errors.append(f"{label}: unknown status {status!r}")
        rules = entry.get("rules", [])
        evidence = entry.get("evidence", [])
        if status == "checked" and not rules and not evidence:
            errors.append(f"{label}: checked needs the rules or the service tests that verify it")
        if status != "checked" and (rules or evidence):
            errors.append(f"{label}: only checked requirements list rules or evidence")
        for test in evidence:
            if not (repo / test).is_file():
                errors.append(f"{label}: evidence {test} does not exist")
        for rule in rules:
            if rule not in known:
                errors.append(f"{label}: unknown rule {rule!r}")
        if not str(entry.get("note", "")).strip():
            errors.append(f"{label}: needs a note")
    if len(seen) != ASVS_COUNT:
        errors.append(f"{ASVS_MATRIX}: {len(seen)} requirements, expected the {ASVS_COUNT} of Levels 1 and 2")
    return errors


def asvs_summary(repo):
    matrix = json.loads((repo / ASVS_MATRIX).read_text(encoding="utf-8"))
    counts = {s: sum(r["status"] == s for r in matrix["requirements"]) for s in sorted(ASVS_STATUSES)}
    return (f"; ASVS {matrix['version']} Level {matrix['level']}: {len(matrix['requirements'])} requirements, "
            + ", ".join(f"{s} {n}" for s, n in counts.items()))


def main(argv):
    repo = Path(argv[1]).resolve() if len(argv) > 1 else Path(__file__).resolve().parents[1]
    errors = validate(repo)
    if errors:
        print("\n".join(f"ERROR: {e}" for e in errors))
        return 1
    entries = json.loads((repo / "config/standards/registry.json").read_text(encoding="utf-8"))["standards"]
    counts = {s: sum(e["state"] == s for e in entries) for s in sorted(STATES)}
    catalog = json.loads((repo / INTEGRATION_REGISTRY).read_text(encoding="utf-8"))
    rules = catalog["rules"]
    rule_counts = {s: sum(r["state"] == s for r in rules) for s in sorted(STATES)}
    print(f"Standards registry valid: {len(entries)} standards; "
          + ", ".join(f"{s} {n}" for s, n in counts.items() if n)
          + f"; {len(rules)} integration test rules in {len(catalog['categories'])} categories; "
          + ", ".join(f"{s} {n}" for s, n in rule_counts.items() if n)
          + f"; {sum(not r['conditional'] for r in rules)} always required when their category applies"
          + security_summary(repo) + asvs_summary(repo))
    return 0


def security_summary(repo):
    catalog = json.loads((repo / SECURITY_REGISTRY).read_text(encoding="utf-8"))
    gates = catalog["gates"]
    gate_counts = {s: sum(g["state"] == s for g in gates) for s in sorted(STATES)}
    tests = [r for r in catalog["rules"] if r["kind"] == "test"]
    return (f"; {len(gates)} security gates, " + ", ".join(f"{s} {n}" for s, n in gate_counts.items() if n)
            + f"; {len(catalog['rules'])} security rules, {len(tests)} tests "
            f"({sum(not r['conditional'] for r in tests)} always required when a capability applies) and "
            f"{len(catalog['rules']) - len(tests)} static")


if __name__ == "__main__":
    sys.exit(main(sys.argv))
