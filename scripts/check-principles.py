#!/usr/bin/env python3
"""Validate the principle verification registry (config/principles/registry.json).

Checks that keep the registry honest:
1. Coverage: every principle in the `How` table of knowledge/principles/01-11 has exactly one
   entry with the same name and document, and there are no extra entries.
2. State consistency: `enforced` has at least one gating verifier; `report-only` has verifiers
   and none of them gate; `deferred` and `manual` have none.
3. Reference integrity: every verifier names a rule that exists in that tool's configuration,
   and its check script exists.
4. CI wiring: every gating verifier's check runs in a workflow under .github/workflows, so
   "enforced" means enforced in CI, not merely runnable.

Usage: python3 scripts/check-principles.py [repository-root]
"""
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

STATES = {"enforced", "report-only", "deferred", "not-yet-applicable", "manual"}


def knowledge_principles(repo):
    found = {}
    for doc in sorted((repo / "knowledge/principles").glob("[01][0-9]-*.md")):
        text = doc.read_text(encoding="utf-8")
        match = re.search(r"^## How\n(.*?)^## ", text, re.S | re.M)
        if not match or doc.name.startswith("12-") or doc.name.startswith("13-"):
            continue
        rows = [line for line in match.group(1).splitlines() if line.startswith("| ") and not line.startswith("|---")]
        for row in rows[1:]:
            found[(str(doc.relative_to(repo)), row.strip("| ").split("|")[0].strip())] = True
    return set(found)


def rule_exists(repo, tool, rule):
    """True when `rule` is defined in the configuration of `tool` in this repository."""
    def read(path):
        file = repo / path
        return file.read_text(encoding="utf-8") if file.is_file() else ""

    def tools_manifest():
        file = repo / "config/tools/tools.json"
        return json.loads(file.read_text(encoding="utf-8")) if file.is_file() else {}

    if tool == "archunit":
        rules = "tools/archunit/src/test/java/com/kbi/factory/architecture/"
        if rule == "hexagonal-responsibilities":
            return (repo / rules / "HexagonalRules.java").is_file()
        return any(f'"{rule}"' in read(rules + name)
                   for name in ("PrincipleRules.java", "HexagonalRules.java", "PackageCycles.java", "PatternRules.java", "ComponentRules.java"))
    if tool == "pmd":
        refs = set()
        for ruleset in ("config/pmd/structure.xml", "config/pmd/principles.xml", "config/pmd/standards.xml"):
            if (repo / ruleset).is_file():
                refs |= {r.attrib["ref"].rsplit("/", 1)[-1] for r in ET.parse(repo / ruleset).getroot()
                         if r.tag.endswith("}rule") and "ref" in r.attrib}
        return rule in refs
    if tool == "pmd-cpd":
        return rule == "duplication" and (repo / "scripts/check-duplication.sh").is_file()
    if tool == "sonarqube":
        return rule == "quality-gate" and "sonar.qualitygate.wait=true" in read("config/sonarqube/sonar-project.properties")
    if tool == "checkstyle":
        config = read("config/checkstyle/google_checks.xml")
        return bool(config) and (rule == "google_checks" or f'<module name="{rule}"' in config)
    if tool == "semgrep":
        return any(re.search(rf"^\s*- id: {re.escape(rule)}\s*$", p.read_text(encoding="utf-8"), re.M)
                   for p in (repo / "config/semgrep/rules").glob("*.yaml"))
    if tool == "gitleaks":
        return rule == "default-rules" and re.search(r"^useDefault\s*=\s*true", read("config/gitleaks/gitleaks.toml"), re.M)
    if tool == "spectral":
        ruleset = read("config/spectral/ruleset.yaml")
        return bool(ruleset) and (rule in ruleset if rule.startswith("spectral:") else re.search(rf"^  {re.escape(rule)}:", ruleset, re.M))
    if tool == "graphql-diff":
        return rule == "backward-compatibility" and (repo / "tools/graphql-diff/package.json").is_file()
    if tool == "asyncapi-diff":
        if rule == "payload-compatibility":  # DEC-011 Q2
            return "function comparePayloads" in read("tools/asyncapi-diff/payload.cjs")
        return rule == "backward-compatibility" and (repo / "tools/asyncapi-diff/package.json").is_file()
    if tool == "maven-enforcer":
        rules_file = repo / "config/maven/enforcer-rules.xml"
        return rules_file.is_file() and rule in {child.tag for child in ET.parse(rules_file).getroot().find("rules")}
    if tool == "trivy":
        # Vulnerabilities (DEC-002, DEC-008 Q6) and licenses (DEC-008 Q7), both in scripts/dependency-gate.py.
        gate = read("scripts/dependency-gate.py")
        return tool in tools_manifest() and (rule == "vulnerabilities" or (rule == "licenses" and "license_gate" in gate))
    if tool in ("google-java-format", "openapi-diff", "k6"):
        expected = {"google-java-format": "formatting", "openapi-diff": "backward-compatibility",
                    "k6": "thresholds"}[tool]
        return rule == expected and tool in tools_manifest()
    if tool == "zap":
        # The ZAP API scan of a deployed service (DEC-013 K25), gated by scripts/test-deployed.py.
        return rule == "high-risk" and tool in tools_manifest() and "def zap_gate" in read("scripts/test-deployed.py")
    if tool == "data-isolation":
        # Each database reachable only from its own service, probed in the throwaway stack (DEC-013 K9).
        return rule == "cross-service-access" and "def data_isolation" in read("scripts/test-deployed.py")
    if tool in ("sloth", "promtool"):
        # SLO rules generated by Sloth from services/<name>/slo.yaml, checked and unit-tested with
        # promtool by scripts/check-slo.py (DEC-013 K38 Q3).
        expected = {"sloth": "generated-rules", "promtool": "rule-tests"}[tool]
        return rule == expected and tool in tools_manifest() and "def check_service" in read("scripts/check-slo.py")
    if tool == "structurizr":
        # The C4 model, validated with the Structurizr CLI and checked for every service (DEC-013 K8).
        return rule == "workspace-validation" and tool in tools_manifest() and "def validate" in read("scripts/check-c4.py")
    if tool == "schemathesis":
        # Contract fuzzing of a deployed service (DEC-013 K25).
        return rule == "contract-conformance" and (repo / "tools/python/schemathesis.txt").is_file()
    if tool == "rest-assured":
        # End-to-end workflows (*E2E) against a deployed service (DEC-013 K25).
        return rule == "workflows" and any((repo / "services").glob("*/src/test/java/**/*E2E.java"))
    if tool == "junit":
        # One test class of a service, run by its build in CI; the rule is the class name.
        return bool(re.fullmatch(r"[A-Z]\w*(Test|IT)", rule)) and any((repo / "services").glob(f"*/src/test/java/**/{rule}.java"))
    if tool == "container-structure-test":
        # Image structure of every service with a Dockerfile (DEC-013 K24), run by scripts/check-image.py.
        return rule == "image-structure" and tool in tools_manifest() and (repo / "scripts/check-image.py").is_file()
    if tool == "cyclonedx":
        # The build SBOM of every service (DEC-013 K1), checked by scripts/check-sbom.py.
        return rule == "sbom-inventory" and (repo / "scripts/check-sbom.py").is_file()
    if tool == "jacoco":
        return rule in ("line-coverage", "branch-coverage") and (repo / "scripts/check-test-quality.py").is_file()
    if tool == "pit":
        return rule == "mutation-score" and (repo / "scripts/check-test-quality.py").is_file()
    if tool == "conftest":
        # A Rego package, or one policy file (for example architecture.rego) of the policy directory.
        policies = repo / "config/conftest/policy"
        if rule.endswith(".rego"):
            return (policies / rule).is_file() and not rule.endswith("_test.rego")
        return any(re.search(rf"^package {re.escape(rule)}$", p.read_text(encoding="utf-8"), re.M)
                   for p in policies.glob("*.rego"))
    if tool == "jsonschema":
        return (repo / "config/schemas" / rule).is_file()
    if tool == "github-actions":
        return (repo / ".github/workflows" / rule).is_file()
    if tool == "principle-registry":
        return rule == "coverage-and-references"
    if tool == "docs":
        if rule == "runbook-sections":
            return "def runbook_errors" in read("scripts/check-docs.py")
        return rule in ("links", "knowledge-structure", "decision-records") and (repo / "scripts/check-docs.py").is_file()
    if tool == "delivery":
        # Local delivery (DEC-013 K24), its steps tested with fakes by scripts/test-deliver-local.py in CI (DEC-013 K28 Q1).
        script, test = read("scripts/deliver-local.py"), read("scripts/test-deliver-local.py")
        markers = {
            "release-version": ("release_version.next_version(", "# Release versions."),
            "sign-and-attest": ('"attest"', '("verify-attestation", "slsaprovenance1")'),
            "deploy-by-digest": ('say("- deploy by digest")', '"deployed by digest, not by tag"'),
            "rollback": ('say(f"- roll back to {previous}', "rolled back to the previous digest"),
            "previous-release": ('"--previous", previous', "the previous release runs against the new schema"),
        }
        return rule in markers and markers[rule][0] in script and markers[rule][1] in test
    if tool == "restore-drill":
        # Restore drill of a delivery backup (STD-DB-09, STD-REL-09), run by delivery before deploying and
        # tested with a fake shell by scripts/test-restore-drill.py in CI.
        script, test = read("scripts/restore-drill.py"), read("scripts/test-restore-drill.py")
        markers = {
            "integrity": ("def problems(", "a round trip that differs"),
            "recovery-measurement": ('"recoveryTimeSeconds"', "recovery point and time are measured"),
        }
        return (rule in markers and markers[rule][0] in script and markers[rule][1] in test
                and "restore-drill.py" in read("scripts/deliver-local.py"))
    if tool == "changelog":
        # Release notes in annotated release tags and version consistency (DEC-013 K27 Q1).
        return (rule in ("release-notes", "version-consistency") and "def inconsistent" in read("scripts/changelog.py")
                and "changelog.notes(" in read("scripts/deliver-local.py"))
    if tool == "commits":
        return rule == "conventional-commits" and (repo / "config/commits/conventional-commits.json").is_file()
    if tool == "nullaway":
        return rule == "NullAway" and "-Xep:NullAway:ERROR" in read("config/maven/nullaway-compiler-plugin.xml")
    if tool == "error-prone":
        # Error Prone's default checks, every warning an error (DEC-013 K22).
        template = read("config/maven/nullaway-compiler-plugin.xml")
        return (rule == "default-checks" and "-Xplugin:ErrorProne" in template and "<arg>-Werror</arg>" in template
                and not re.search(r"-XepDisableAll(Checks|Warnings)|-XepAllErrorsAsWarnings", template))
    if tool == "integration-evidence":
        return rule == "rule-evidence" and (repo / "scripts/check-integration-tests.py").is_file()
    if tool == "sqlfluff":
        return rule == "lint" and (repo / "tools/python/sqlfluff.txt").is_file() and (repo / "config/sql/.sqlfluff").is_file()
    if tool == "sql-conventions":
        if rule == "expand-only":
            # DEC-013 K32 Q1: migrations from a service's configured version on keep the previous release working.
            return "def expand_only_errors" in read("scripts/sql-conventions.py") and (repo / "config/sql/expand-only.json").is_file()
        if rule == "released-migrations":
            # A migration in a service's newest release tag never changes: Flyway checksums cover the whole file.
            return "def released_errors" in read("scripts/sql-conventions.py")
        return rule in ("naming", "audit-columns", "data-dictionary") and (repo / "scripts/sql-conventions.py").is_file()
    if tool == "asvs-matrix":
        return rule == "requirement-coverage" and (repo / "config/standards/asvs.json").is_file()
    if tool == "git-hooks":
        # The local commit-msg hook (DEC-009); it never gates in CI.
        return rule == "commit-msg" and (repo / "scripts/hooks" / rule).is_file()
    if tool == "test-quality":
        return rule == "service-build" and (repo / "scripts/check-test-quality.py").is_file()
    if tool == "vale":
        ini = read("config/prd/.vale.ini")
        styles = repo / "config/prd/styles/PRD"
        if not (tool in tools_manifest() and ini and styles.is_dir()):
            return False
        if rule == "PRD":
            return "BasedOnStyles = PRD" in ini and any(styles.glob("*.yml"))
        return (styles / f"{rule}.yml").is_file()
    if tool == "lychee":
        return rule == "links-and-anchors" and tool in tools_manifest() and (repo / "config/prd/lychee.toml").is_file()
    if tool == "markdownlint-cli2":
        return (rule == "prd-formatting" and (repo / "config/prd/.markdownlint-cli2.jsonc").is_file()
                and '"markdownlint-cli2"' in read("tools/prd/package.json"))
    if tool == "cspell":
        return (rule == "prd-spelling" and (repo / "config/prd/cspell.json").is_file()
                and '"cspell"' in read("tools/prd/package.json"))
    if tool == "prd-blocks":
        validator = read("tools/prd/validate.mjs")
        markers = {"gherkin": "function validateGherkin", "mermaid": "async function validateMermaid"}
        return rule in markers and markers[rule] in validator
    if tool == "prd-immutability":
        return rule == "approved-immutable" and "def immutability_errors" in read("scripts/check-prd.py")
    return None  # unknown tool


def workflow_text(repo):
    return "\n".join(p.read_text(encoding="utf-8") for p in sorted((repo / ".github/workflows").glob("*.yml")))


def verifier_errors(repo, label, state, verifiers, workflows):
    """State/verifier consistency, rule existence and CI wiring; shared with the architecture registry."""
    errors = []
    gates = [v for v in verifiers if v.get("gate")]
    if state == "enforced" and not gates:
        errors.append(f"{label}: enforced without a gating verifier")
    if state == "report-only" and (not verifiers or gates):
        errors.append(f"{label}: report-only needs verifiers and none may gate")
    if state in ("deferred", "manual") and verifiers:
        errors.append(f"{label}: {state} must not list verifiers")
    for verifier in verifiers:
        tool, rule, check = verifier.get("tool"), verifier.get("rule"), verifier.get("check", "")
        exists = rule_exists(repo, tool, rule)
        if exists is None:
            errors.append(f"{label}: unknown verifier tool {tool!r}")
        elif not exists:
            errors.append(f"{label}: {tool} rule {rule!r} is not defined in the repository configuration")
        if not (repo / check).is_file():
            errors.append(f"{label}: check {check} does not exist")
        elif verifier.get("gate") and state == "enforced" and not check.startswith(".github/") and check not in workflows:
            errors.append(f"{label}: gating check {check} is not run by any CI workflow")
    return errors


def trigger_errors(repo, label, state, trigger):
    """Deferred and not-yet-applicable entries name what must exist first (config/follow-ups/triggers.json)."""
    file = repo / "config/follow-ups/triggers.json"
    triggers = json.loads(file.read_text(encoding="utf-8"))["triggers"] if file.is_file() else {}
    if state in ("deferred", "not-yet-applicable"):
        if trigger not in triggers:
            return [f"{label}: {state} needs a trigger from config/follow-ups/triggers.json, not {trigger!r}"]
    elif trigger is not None:
        return [f"{label}: only deferred and not-yet-applicable entries have a trigger"]
    return []


def validate(repo):
    errors = []
    registry_path = repo / "config/principles/registry.json"
    try:
        entries = json.loads(registry_path.read_text(encoding="utf-8"))["principles"]
    except (OSError, ValueError, KeyError) as error:
        return [f"Unreadable registry {registry_path}: {error}"]
    workflows = workflow_text(repo)

    seen_ids, seen_principles = set(), set()
    for entry in entries:
        label = entry.get("id", "<no id>")
        key = (entry.get("document"), entry.get("principle"))
        if label in seen_ids:
            errors.append(f"{label}: duplicate id")
        if key in seen_principles:
            errors.append(f"{label}: duplicate entry for {key[1]} in {key[0]}")
        seen_ids.add(label)
        seen_principles.add(key)

        state, verifiers = entry.get("state"), entry.get("verifiers", [])
        if state not in STATES:
            errors.append(f"{label}: unknown state {state!r}")
        errors.extend(verifier_errors(repo, label, state, verifiers, workflows))
        errors.extend(trigger_errors(repo, label, state, entry.get("trigger")))

    expected = knowledge_principles(repo)
    for document, principle in sorted(expected - seen_principles):
        errors.append(f"Missing registry entry: {principle} ({document})")
    for document, principle in sorted(seen_principles - expected):
        errors.append(f"Registry entry without a knowledge principle: {principle} ({document})")
    return errors


def main(argv):
    repo = Path(argv[1]).resolve() if len(argv) > 1 else Path(__file__).resolve().parents[1]
    errors = validate(repo)
    if errors:
        print("\n".join(f"ERROR: {e}" for e in errors))
        return 1
    entries = json.loads((repo / "config/principles/registry.json").read_text(encoding="utf-8"))["principles"]
    counts = {s: sum(e["state"] == s for e in entries) for s in sorted(STATES)}
    print(f"Principle registry valid: {len(entries)} principles; " + ", ".join(f"{s} {n}" for s, n in counts.items() if n))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
