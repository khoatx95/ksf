#!/usr/bin/env python3
"""Report test coverage (JaCoCo) and test effectiveness (PIT) for services under services/.

Each Java service declares its reports in services/<name>/test-quality.json
(schema: config/schemas/test-quality.schema.json):

    {
      "buildCommand": ["./mvnw", "--batch-mode", "verify", "org.pitest:pitest-maven:mutationCoverage"],
      "jacocoReports": ["target/site/jacoco/jacoco.xml"],
      "pitReports": ["target/pit-reports/mutations.xml"],
      "thresholds": {"lineCoverage": 0.8, "branchCoverage": 0.7, "mutationScore": 0.6},
      "thresholdsDecision": "knowledge/decisions/DEC-NNN-....md"
    }

Per DEC-001 the metrics are report-only. Thresholds apply only when a service sets them,
and then they must cite a decided record. Exit codes: 0 pass or skip, 1 a threshold
missed, 2 invalid configuration, a failed build or a missing report (no evidence).
"""
import json
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET

import decision_records
import prebuilt_services

REPO = Path(__file__).resolve().parents[1]
METRICS = ("lineCoverage", "branchCoverage", "mutationScore")


class ConfigError(Exception):
    pass


def load_config(service, path):
    config = json.loads(path.read_text(encoding="utf-8"))
    allowed = {"buildCommand", "jacocoReports", "pitReports", "thresholds", "thresholdsDecision"}
    if not isinstance(config, dict) or set(config) - allowed:
        raise ConfigError(f"unknown keys {sorted(set(config) - allowed)}" if isinstance(config, dict) else "not an object")
    for key in ("jacocoReports", "pitReports"):
        reports = config.get(key)
        if not isinstance(reports, list) or not reports or not all(isinstance(r, str) and r for r in reports):
            raise ConfigError(f"{key} must be a non-empty list of report paths")
        for report in reports:
            if Path(report).is_absolute() or ".." in Path(report).parts:
                raise ConfigError(f"{key} entries must stay inside the service: {report}")
    command = config.get("buildCommand")
    if command is not None and (not isinstance(command, list) or not command
                                or not all(isinstance(a, str) and a for a in command)):
        raise ConfigError("buildCommand must be a non-empty list of strings")
    thresholds = config.get("thresholds")
    if thresholds is not None:
        if not isinstance(thresholds, dict) or not thresholds or set(thresholds) - set(METRICS) or not all(
                isinstance(v, (int, float)) and not isinstance(v, bool) and 0 <= v <= 1 for v in thresholds.values()):
            raise ConfigError(f"thresholds must map {', '.join(METRICS)} to fractions between 0 and 1")
        decision = config.get("thresholdsDecision")
        if not isinstance(decision, str):
            raise ConfigError("thresholds require thresholdsDecision: the decided record that set them")
        try:
            decision_records.read_decided(REPO, decision, "thresholdsDecision")
        except ValueError as error:
            raise ConfigError(f"thresholdsDecision must be an existing decided record: {error}") from None
    elif "thresholdsDecision" in config:
        raise ConfigError("thresholdsDecision without thresholds")
    return config


def jacoco(paths):
    covered = {"LINE": [0, 0], "BRANCH": [0, 0]}
    for path in paths:
        root = ET.parse(path).getroot()
        for counter in root.findall("counter"):  # report-level totals only
            if counter.get("type") in covered:
                covered[counter.get("type")][0] += int(counter.get("covered"))
                covered[counter.get("type")][1] += int(counter.get("covered")) + int(counter.get("missed"))
    return {"lineCoverage": ratio(*covered["LINE"]), "branchCoverage": ratio(*covered["BRANCH"])}


def pit(paths):
    detected = total = 0
    for path in paths:
        for mutation in ET.parse(path).getroot().iter("mutation"):
            total += 1
            detected += mutation.get("detected") == "true"
    return {"mutationScore": ratio(detected, total)}


def ratio(part, whole):
    return None if whole == 0 else part / whole


def check_service(service):
    config = load_config(service, service / "test-quality.json")
    built = prebuilt_services.started(service) if "buildCommand" in config else None
    if built is not None:
        print("  reusing the pre-commit hook's build (DEC-009)")
    elif "buildCommand" in config:
        build = subprocess.run(config["buildCommand"], cwd=service)
        if build.returncode != 0:
            raise ConfigError(f"build command failed with exit code {build.returncode}")
    reports = {}
    for key in ("jacocoReports", "pitReports"):
        reports[key] = [service / r for r in config[key]]
        missing = [str(p.relative_to(service)) for p in reports[key] if not p.is_file()]
        if missing:
            raise ConfigError(f"missing reports (no evidence): {', '.join(missing)}")
        if built is not None:
            try:
                prebuilt_services.require_fresh(reports[key], built, key)
            except ValueError as error:
                raise ConfigError(f"{error} (no evidence)") from error
    metrics = {**jacoco(reports["jacocoReports"]), **pit(reports["pitReports"])}
    failures = []
    for name in METRICS:
        value = metrics[name]
        limit = config.get("thresholds", {}).get(name)
        shown = "n/a (nothing measured)" if value is None else f"{value:.1%}"
        verdict = "report only" if limit is None else (
            "PASS" if value is not None and value >= limit else "FAIL")
        print(f"  {name}: {shown}" + ("" if limit is None else f" (threshold {limit:.0%})") + f" [{verdict}]")
        if verdict == "FAIL":
            failures.append(name)
    return failures


def main(argv):
    if len(argv) > 2:
        print(f"Usage: {argv[0]} [services-directory]", file=sys.stderr)
        return 2
    root = Path(argv[1] if len(argv) == 2 else REPO / "services").resolve()
    if not root.is_dir():
        print(f"Services directory does not exist: {root}", file=sys.stderr)
        return 2
    services = sorted(p.parent for p in root.glob("*/test-quality.json"))
    if not services:
        print(f"SKIP: No services with test-quality.json under {root}.")
        return 0
    status = 0
    for service in services:
        print(f"{service.name}:")
        try:
            if check_service(service):
                status = max(status, 1)
        except (ConfigError, ValueError, ET.ParseError, OSError) as error:
            print(f"  ERROR: {error}")
            status = 2
    return status


if __name__ == "__main__":
    sys.exit(main(sys.argv))
