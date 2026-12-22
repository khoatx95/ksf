#!/usr/bin/env python3
"""Integration test evidence gate (knowledge/standards/15-integration-tests.md, DEC-007 Q3), also for
the behavioral rules of the security gate catalog (knowledge/standards/16-security-gates.md, DEC-008 Q2).

For every service with services/<name>/integration-tests.json (schema:
config/schemas/integration-tests.schema.json):

1. Runs `buildCommand` when the declaration has one, for example ./mvnw --batch-mode verify.
2. Finds the rules its capabilities require: the declared capabilities together with the ones
   its build, code and declarations show (config/standards/integration-tests.json). Conditional
   rules listed in `notApplicable`, and rules waived by a decided record, are not required. A
   security rule's waiver needs an expiry date; an expired waiver is an invalid declaration.
3. Reads the JUnit @Tag rule IDs of its *IT test classes and the Failsafe TEST-*.xml reports. Each
   required rule needs at least one tagged test that ran and passed. A rule without a tagged test,
   with a tagged test that did not run, or with a failed, erroring or skipped tagged test fails.
   Tests tagged with an equivalent rule (`sameAs` in the security catalog) count for both.

Exit codes: 0 every required rule passed, or no service declares integration tests (skip);
1 a required rule has no passing evidence; 2 an invalid declaration, a failed build or missing
reports (no evidence).

Usage: python3 scripts/check-integration-tests.py [services-directory]
"""
import importlib.util
from pathlib import Path
import json
import subprocess
import sys
import xml.etree.ElementTree as ET

import integration_tests
import prebuilt_services

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("services_inventory", Path(__file__).with_name("services-inventory.py"))
inventory = importlib.util.module_from_spec(spec)
spec.loader.exec_module(inventory)


class EvidenceError(Exception):
    pass


def tagged_tests(service):
    """[{class (fully qualified), method, tags}] of the *IT classes under src/test/java."""
    tagged = []
    for path in sorted(service.rglob("*IT.java")):
        relative = path.relative_to(service)
        if inventory.EXCLUDED.intersection(relative.parts[:-1]) or "/src/test/java/" not in "/" + relative.as_posix():
            continue
        scanned = integration_tests.scan_test_source(path.read_text(encoding="utf-8", errors="replace"), path.stem)
        prefix = scanned["package"] + "." if scanned["package"] else ""
        tagged += [{**test, "class": prefix + test["class"]} for test in scanned["tests"]]
    return tagged


def check_service(service, catalog):
    config = json.loads((service / "integration-tests.json").read_text(encoding="utf-8"))
    problems = integration_tests.declaration_problems(REPO, catalog, service.name, config)
    if problems:
        raise EvidenceError("invalid integration-tests.json: " + "; ".join(problems))
    facts = inventory.service_facts(service, catalog)
    detected = facts["integrationTests"]["detected"]
    undeclared = sorted(set(detected) - set(config["capabilities"]))
    if undeclared:
        print(f"  capabilities shown but not declared (also required here): {', '.join(undeclared)}")
    capabilities = set(config["capabilities"]) | set(detected)
    exempt = set(config.get("notApplicable", {})) | {w["rule"] for w in config.get("waivers", [])}
    required = {rule for rule in integration_tests.required_rules(catalog, capabilities) if rule not in exempt}

    built = prebuilt_services.started(service) if "buildCommand" in config else None
    if built is not None:
        print("  reusing the pre-commit hook's build (DEC-009)")
    elif "buildCommand" in config:
        build = subprocess.run(config["buildCommand"], cwd=service)
        if build.returncode != 0:
            raise EvidenceError(f"build command failed with exit code {build.returncode}")
    directories = [service / d for d in config["failsafeReports"]]
    missing = [str(d.relative_to(service)) for d in directories if not d.is_dir() or not any(d.glob("TEST-*.xml"))]
    if missing and required:
        raise EvidenceError(f"no Failsafe reports in {', '.join(missing)} (no evidence)")
    if built is not None:
        try:
            prebuilt_services.require_fresh([r for d in directories if d.is_dir() for r in d.glob("TEST-*.xml")],
                                            built, "Failsafe reports")
        except ValueError as error:
            raise EvidenceError(f"{error} (no evidence)") from error
    results = integration_tests.failsafe_results([d for d in directories if d.is_dir()])
    verdicts = integration_tests.evaluate(required, tagged_tests(service), results, integration_tests.aliases(catalog))
    failed = sorted(rule for rule, (verdict, _) in verdicts.items() if verdict == "FAIL")
    print(f"  capabilities: {', '.join(sorted(capabilities)) or 'none'}")
    print(f"  required rules: {len(required)}; passed {len(required) - len(failed)}; failed {len(failed)}; "
          f"not applicable {len(config.get('notApplicable', {}))}; waived {len(config.get('waivers', []))}")
    for rule in failed:
        print(f"  FAIL {rule}: {verdicts[rule][1]}")
    return failed


def main(argv):
    if len(argv) > 2:
        print(f"Usage: {argv[0]} [services-directory]", file=sys.stderr)
        return 2
    root = Path(argv[1] if len(argv) == 2 else REPO / "services").resolve()
    if not root.is_dir():
        print(f"Services directory does not exist: {root}", file=sys.stderr)
        return 2
    services = sorted(p.parent for p in root.glob("*/integration-tests.json"))
    if not services:
        print(f"SKIP: No services with integration-tests.json under {root}.")
        return 0
    catalog = integration_tests.registry(REPO)
    status = 0
    for service in services:
        print(f"{service.name}:")
        try:
            if check_service(service, catalog):
                status = max(status, 1)
        except (EvidenceError, ValueError, ET.ParseError, OSError) as error:
            print(f"  ERROR: {error}")
            status = 2
    return status


if __name__ == "__main__":
    sys.exit(main(sys.argv))
