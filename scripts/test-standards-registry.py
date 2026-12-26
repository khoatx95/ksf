#!/usr/bin/env python3
"""Verify scripts/check-standards-registry.py: the real registry passes, a temporary copy of the
inputs it reads passes unchanged, and each kind of drift in that copy is caught."""
import copy
import json
from pathlib import Path
import shutil
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
# Only what the validator reads; never the root application sources or build output.
INPUTS = ("knowledge", "config", "scripts", ".github", "tools/archunit/src", "tools/asyncapi-diff/package.json", "tools/graphql-diff/package.json", "tools/asyncapi-diff/payload.cjs",
          "tools/prd/package.json", "tools/prd/validate.mjs", "tools/python", "services")
IGNORE = shutil.ignore_patterns("__pycache__", "node_modules", "target", ".mvn")


def run(root):
    result = subprocess.run(["python3", str(REPO / "scripts/check-standards-registry.py"), str(root)],
                            text=True, capture_output=True)
    return result.returncode, result.stdout + result.stderr


status, output = run(REPO)
if status != 0:
    raise AssertionError(f"The repository registry must be valid:\n{output}")

with tempfile.TemporaryDirectory(prefix="kbi standards registry ") as temporary:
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
    registry_file = root / "config/standards/registry.json"
    original = json.loads(registry_file.read_text())

    def case(name, mutate, expected):
        registry = copy.deepcopy(original)
        mutate(registry)
        registry_file.write_text(json.dumps(registry))
        code, text = run(root)
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def find(registry, standard_id):
        return next(e for e in registry["standards"] if e["id"] == standard_id)

    def drop(registry, standard_id):
        registry["standards"].remove(find(registry, standard_id))

    case("uncovered row", lambda r: drop(r, "STD-API-07"),
         "Missing registry entry for the standard 'Pagination conventions' in knowledge/standards/03-api-standards.md")
    case("unknown row", lambda r: find(r, "STD-API-07")["source"].update(row="Invented"),
         "no standards table row 'Invented'")
    case("row cited twice", lambda r: find(r, "STD-API-07")["source"].update(row="Idempotency conventions"),
         "is already cited by")
    case("group and document disagree", lambda r: find(r, "STD-CODE-01").update(id="STD-API-99"),
         "group API belongs to knowledge/standards/03-*.md")
    case("standard differs from row", lambda r: find(r, "STD-CODE-01").update(standard="Java style"),
         "standard must repeat the cited row")
    case("unknown coverage", lambda r: find(r, "STD-CODE-01").update(coverage="complete"), "unknown coverage")
    case("unknown gate", lambda r: find(r, "STD-CODE-01").update(gates=["nightly"]), "gates are one or more of")
    case("unknown ArchUnit rule", lambda r: find(r, "STD-ARCH-03")["verifiers"][0].update(rule="ARCH-INVENTED"),
         "archunit rule 'ARCH-INVENTED' is not defined")
    case("unknown PMD rule", lambda r: find(r, "STD-CODE-07")["verifiers"][0].update(rule="AvoidCatchingGenericException"),
         "pmd rule 'AvoidCatchingGenericException' is not defined")
    case("unknown docs rule", lambda r: find(r, "STD-DOC-01")["verifiers"][0].update(rule="spelling"),
         "docs rule 'spelling' is not defined")
    case("unknown vale rule", lambda r: next(v for v in find(r, "STD-DOC-09")["verifiers"] if v["tool"] == "vale").update(rule="Invented"),
         "vale rule 'Invented' is not defined")
    case("unknown prd-blocks rule", lambda r: next(v for v in find(r, "STD-DOC-09")["verifiers"] if v["tool"] == "prd-blocks").update(rule="plantuml"),
         "prd-blocks rule 'plantuml' is not defined")
    case("enforced without gate", lambda r: [v.update(gate=False) for v in find(r, "STD-DEP-02")["verifiers"]],
         "enforced without a gating verifier")
    case("not-yet-applicable with verifiers", lambda r: find(r, "STD-MSG-02")["verifiers"].append(
        {"tool": "spectral", "rule": "spectral:oas", "gate": False, "check": "scripts/check-api.sh"}),
         "not-yet-applicable must not list verifiers")
    case("not-yet-applicable without applicableWhen", lambda r: find(r, "STD-MSG-02").pop("applicableWhen"),
         "not-yet-applicable needs applicableWhen")
    # The cases turn a standard that waits for a trigger into a deferred one.
    case("deferred without unverified", lambda r: find(r, "STD-MSG-02").update(state="deferred"),
         "deferred needs unverified")
    case("missing trigger",
         lambda r: (find(r, "STD-MSG-02").update(state="deferred", unverified="Not decided."),
                    find(r, "STD-MSG-02").pop("trigger")),
         "deferred needs a trigger from config/follow-ups/triggers.json")
    case("manual without review", lambda r: find(r, "STD-ARCH-05").pop("manualReview"), "manual needs manualReview")
    case("duplicate id", lambda r: find(r, "STD-CODE-02").update(id="STD-CODE-01"), "ids are unique")

    registry_file.write_text(json.dumps(original))
    workflow = root / ".github/workflows/standards-verification.yml"
    workflow.write_text(workflow.read_text().replace("python3 scripts/check-commits.py", "echo skipped"))
    code, text = run(root)
    if code != 1 or "gating check scripts/check-commits.py is not run by any CI workflow" not in text:
        raise AssertionError(f"A gate missing from CI must fail:\n{text}")
    shutil.copy(REPO / ".github/workflows/standards-verification.yml", workflow)

    knowledge = root / "knowledge/standards/03-api-standards.md"
    knowledge.write_text(knowledge.read_text().replace(
        "| REST conventions |", "| Webhook conventions | Consistent callbacks |\n| REST conventions |"))
    code, text = run(root)
    if code != 1 or "Missing registry entry for the standard 'Webhook conventions'" not in text:
        raise AssertionError(f"A new knowledge standard without an entry must fail:\n{text}")

    shutil.copy(REPO / "knowledge/standards/03-api-standards.md", knowledge)

    # The integration test catalog (DEC-007).
    catalog_file = root / "config/standards/integration-tests.json"
    catalog = json.loads(catalog_file.read_text())

    def catalog_case(name, mutate, expected):
        changed = copy.deepcopy(catalog)
        mutate(changed)
        catalog_file.write_text(json.dumps(changed))
        code, text = run(root)
        catalog_file.write_text(json.dumps(catalog))
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def rule(changed, rule_id):
        return next(r for r in changed["rules"] if r["id"] == rule_id)

    catalog_case("uncovered rule", lambda c: c["rules"].remove(rule(c, "IDEM-003")),
                 "knowledge/standards/15-integration-tests.md: rule IDEM-003 is not in config/standards/integration-tests.json")
    catalog_case("unknown rule", lambda c: rule(c, "IDEM-003").update(id="IDEM-099"), "IDEM-099: no rule row")
    catalog_case("drifted text", lambda c: rule(c, "IDEM-003").update(rule="Concurrent requests work"),
                 "IDEM-003: rule text, category or applicability differs")
    catalog_case("drifted applicability", lambda c: rule(c, "API-008").update(conditional=False),
                 "API-008: rule text, category or applicability differs")
    catalog_case("duplicate rule", lambda c: c["rules"].append(copy.deepcopy(rule(c, "START-001"))),
                 "START-001: duplicate rule")
    catalog_case("unknown capability", lambda c: c["categories"][1]["capabilities"].append("graphql"),
                 "IT-02: unknown capability 'graphql'")
    catalog_case("undocumented capability", lambda c: c["capabilities"].pop("multi-tenant"),
                 "capability table")
    catalog_case("unrequired category", lambda c: c["categories"][14].update(capabilities=[]),
                 "IT-15: no capability requires it and it is not a baseline category")
    catalog_case("drifted tools", lambda c: c["categories"][0].update(tools=["JUnit"]),
                 "IT-01: name and catalog tools differ")
    catalog_case("unknown transaction rule", lambda c: c["transactionRules"].append("TX-099"),
                 "transactionRules: unknown rule TX-099")
    catalog_case("enforced without gate", lambda c: rule(c, "DB-001").update(verifiers=[]),
                 "DB-001: enforced without a gating verifier")
    catalog_case("deferred with verifiers", lambda c: rule(c, "DB-001").update(state="deferred", unverified="x",
                                                                               trigger="decision"),
                 "DB-001: deferred must not list verifiers")

    # The security gate catalog (DEC-008).
    security_file = root / "config/standards/security-gates.json"
    security = json.loads(security_file.read_text())

    def security_case(name, mutate, expected):
        changed = copy.deepcopy(security)
        mutate(changed)
        security_file.write_text(json.dumps(changed))
        code, text = run(root)
        security_file.write_text(json.dumps(security))
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def gate(changed, gate_id):
        return next(g for g in changed["gates"] if g["id"] == gate_id)

    security_case("uncovered security rule", lambda c: c["rules"].remove(rule(c, "INPUT-11")),
                  "knowledge/standards/16-security-gates.md: rule INPUT-11 is not in config/standards/security-gates.json")
    security_case("drifted expected result", lambda c: rule(c, "AUTHN-01").update(expected="HTTP 403"),
                  "AUTHN-01: rule, expected result, applicability, equivalent rule or section differ")
    security_case("drifted security applicability", lambda c: rule(c, "AUTHN-07").update(conditional=False),
                  "AUTHN-07: rule, expected result, applicability, equivalent rule or section differ")
    security_case("unknown security capability", lambda c: rule(c, "AUTHN-01").update(capabilities=["oauth"]),
                  "AUTHN-01: unknown capability 'oauth'")
    security_case("duplicated capability", lambda c: c["capabilities"].update(cache={"description": "x", "detect": {}}),
                  "capability 'cache' is defined in both")
    security_case("unknown equivalent", lambda c: rule(c, "AUTHN-01").update(sameAs="AUTHN-999"),
                  "AUTHN-01: sameAs must name another test rule, not AUTHN-999")
    security_case("static rule as equivalent", lambda c: rule(c, "AUTHN-01").update(sameAs="DATA-04"),
                  "AUTHN-01: sameAs must name another test rule, not DATA-04")
    security_case("test rule without evidence", lambda c: rule(c, "AUDIT-01").update(
        verifiers=[{"tool": "semgrep", "rule": "kbi.java.sensitive-data-in-logs", "gate": True,
                    "check": "scripts/check-semgrep.sh"}]),
                  "AUDIT-01: an enforced test rule needs the integration-evidence verifier")
    security_case("static rule with evidence", lambda c: rule(c, "DATA-04")["verifiers"].append(
        {"tool": "integration-evidence", "rule": "rule-evidence", "gate": True,
         "check": "scripts/check-integration-tests.py"}), "DATA-04: a static rule is not checked by the evidence gate")
    security_case("unknown token rule", lambda c: c["tokenRules"].append("DATA-04"),
                  "tokenRules: DATA-04 is not a test rule")
    security_case("drifted gate state", lambda c: gate(c, "SEC-20").update(
        state="enforced", verifiers=[{"tool": "trivy", "rule": "vulnerabilities", "gate": True,
                                      "check": "scripts/check-dependencies.sh"}]),
                  "SEC-20: name, blocking condition and state differ")
    security_case("not-yet-applicable gate without trigger", lambda c: gate(c, "SEC-20").pop("trigger"),
                  "SEC-20")
    security_case("unknown Semgrep rule", lambda c: rule(c, "DATA-05")["verifiers"][0].update(rule="kbi.java.nope"),
                  "kbi.java.nope")

    # The OWASP ASVS matrix (DEC-013 K11 Q12).
    asvs_file = root / "config/standards/asvs.json"
    asvs = json.loads(asvs_file.read_text())

    def asvs_case(name, mutate, expected):
        changed = copy.deepcopy(asvs)
        mutate(changed)
        asvs_file.write_text(json.dumps(changed))
        code, text = run(root)
        asvs_file.write_text(json.dumps(asvs))
        if code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    def requirement(changed, requirement_id):
        return next(r for r in changed["requirements"] if r["id"] == requirement_id)

    asvs_case("missing requirement", lambda c: c["requirements"].pop(), "252 requirements, expected the 253")
    asvs_case("duplicate requirement", lambda c: c["requirements"].append(dict(c["requirements"][0])),
              "duplicate requirement")
    asvs_case("unknown status", lambda c: requirement(c, "V1.2.4").update(status="done"), "unknown status")
    asvs_case("unknown rule", lambda c: requirement(c, "V1.2.4").update(rules=["INPUT-99"]), "unknown rule 'INPUT-99'")
    asvs_case("checked without rules or evidence",
              lambda c: [requirement(c, "V6.2.2").update(status="checked")]
              + [requirement(c, "V6.2.2").pop(k, None) for k in ("rules", "evidence")],
              "checked needs the rules or the service tests")
    asvs_case("missing evidence", lambda c: requirement(c, "V6.2.2").update(
        status="checked", evidence=["services/orders/src/test/java/com/kbi/orders/MissingIT.java"]), "MissingIT.java does not exist")
    asvs_case("rules on a gap", lambda c: requirement(c, "V6.4.3").update(status="gap", rules=["AUTHN-10"]),
              "only checked requirements list rules or evidence")
    asvs_case("missing note", lambda c: requirement(c, "V6.5.1").update(note=" "), "needs a note")

print("Standards registry checks passed: the real registry, uncovered, unknown and doubly cited rows, groups, "
      "coverage, gates, unknown ArchUnit/PMD/docs rules, state mismatches, triggers, duplicate ids, gates outside "
      "CI, new knowledge standards, and for the integration test catalog: uncovered, unknown, drifted and "
      "duplicate rules, unknown and undocumented capabilities, unrequired categories, drifted tools, unknown "
      "transaction rules and state mismatches; and for the security gate catalog: uncovered and drifted rules, "
      "unknown and duplicated capabilities, unknown and static equivalents, test rules without and static rules "
      "with evidence, unknown token rules, drifted gate states, missing triggers and unknown Semgrep rules; and for "
      "the ASVS matrix: missing and duplicate requirements, unknown statuses and rules, checked requirements "
      "without rules or evidence, missing evidence files, rules on gaps and missing notes.")
