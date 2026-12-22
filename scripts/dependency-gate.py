#!/usr/bin/env python3
"""Apply the dependency gates to a Trivy JSON report (vulnerability and license scanners).

Vulnerabilities (DEC-002, thresholds from DEC-008 Q6 and DEC-013 K33 Q3): a CRITICAL vulnerability
fails, with or without a fixed version, and a HIGH one fails when a fixed version exists, unless
config/trivy/exceptions.json accepts that exact finding (manifest, package, installed version and
vulnerability) with an entry that expires within 90 days and that a decided record repeats in a
fenced `trivy-exception` block. All other findings are reported only.

Licenses (DEC-008 Q7, DEC-013 K33 Q4): a package fails when every license it offers is in Trivy's
forbidden category or is strong copyleft (GPL without the Classpath exception), unless
config/trivy/license-exceptions.json accepts it (manifest, package and license) with an unexpired
entry that a decided record repeats in a fenced `trivy-license-exception` block. A package that
also offers another license passes (dual licensing). LGPL, GPL with the Classpath exception, EPL,
MPL and unknown licenses are reported only.

Accepted findings stay visible as APPROVED; exceptions that match nothing are reported as UNUSED.

Usage: dependency-gate.py <trivy.json>
Exit codes: 0 pass, 1 blocking findings, 2 an invalid report or exception.
"""
import collections
from datetime import date, timedelta
import json
from pathlib import Path
import sys

import decision_records

REPO = Path(__file__).resolve().parents[1]
FIELDS = {"target", "package", "installedVersion", "vulnerability", "decision", "expires"}
LICENSE_FIELDS = {"target", "package", "license", "decision", "expires"}
SEVERITIES = ("CRITICAL", "HIGH", "MEDIUM", "LOW", "UNKNOWN")
BLOCKING_SEVERITIES = {"CRITICAL", "HIGH"}
CATEGORIES = ("forbidden", "restricted", "reciprocal", "notice", "permissive", "unencumbered", "unknown")
# A vulnerability exception is temporary: it expires within this many days (DEC-013 K33 Q3).
EXCEPTION_DAYS = 90


def exceptions(repo, file="config/trivy/exceptions.json", fields=FIELDS, block="trivy-exception",
               key_fields=("target", "package", "installedVersion", "vulnerability"), subject="vulnerability"):
    entries = json.loads((repo / file).read_text(encoding="utf-8"))
    if not isinstance(entries, list):
        raise ValueError(f"{file} must be an array")
    approved = {}
    for entry in entries:
        if not isinstance(entry, dict) or set(entry) != fields or not all(isinstance(v, str) for v in entry.values()):
            raise ValueError(f"Entry of {file} needs exactly the string fields {', '.join(sorted(fields))}")
        label = f"Trivy exception for {entry[subject]} in {entry['package']}"
        decision_records.require_unexpired(entry, label)
        if subject == "vulnerability" and date.fromisoformat(entry["expires"]) > date.today() + timedelta(EXCEPTION_DAYS):
            raise ValueError(f"{label} must expire within {EXCEPTION_DAYS} days (DEC-013 K33 Q3), not {entry['expires']}")
        decision_records.require_scope(repo, entry, block, label)
        key = tuple(entry[f] for f in key_fields)
        if key in approved:
            raise ValueError(f"Duplicate scope in {file}: " + " ".join(key))
        approved[key] = entry["decision"]
    return approved


def license_exceptions(repo):
    return exceptions(repo, "config/trivy/license-exceptions.json", LICENSE_FIELDS, "trivy-license-exception",
                      ("target", "package", "license"), "license")


def blocking(vulnerability):
    severity = vulnerability.get("Severity")
    return severity == "CRITICAL" or (severity in BLOCKING_SEVERITIES and bool(vulnerability.get("FixedVersion")))


def gate(report_path, repo=REPO, out=sys.stdout):
    try:
        approved = exceptions(repo)
        approved_licenses = license_exceptions(repo)
        results = json.loads(Path(report_path).read_text(encoding="utf-8")).get("Results") or []
    except (ValueError, OSError, AttributeError) as error:
        print(f"Dependency gate failed: {error}", file=out)
        return 2
    counts = collections.Counter()
    used = set()
    status = 0
    for result in results:
        for vulnerability in result.get("Vulnerabilities") or []:
            counts[vulnerability.get("Severity", "UNKNOWN")] += 1
            if not blocking(vulnerability):
                continue
            key = (result.get("Target"), vulnerability.get("PkgName"), vulnerability.get("InstalledVersion"),
                   vulnerability.get("VulnerabilityID"))
            fixed = vulnerability.get("FixedVersion")
            line = (f"{key[0]}: {key[1]} {key[2]}: {key[3]} ({vulnerability['Severity']}, "
                    f"{'fixed in ' + fixed if fixed else 'no fix yet'})")
            decision = approved.get(key)
            if decision:
                used.add(key)
                print(f"APPROVED {decision} {line}", file=out)
            else:
                status = 1
                print(f"BLOCKING {line}", file=out)
    for key in sorted(approved.keys() - used):
        print(f"UNUSED exception, no matching finding: {' '.join(key)} ({approved[key]})", file=out)
    summary = ", ".join(f"{s} {counts[s]}" for s in SEVERITIES if counts[s]) or "none"
    print(f"Known vulnerabilities: {summary}. Gate (DEC-002, DEC-008 Q6, DEC-013 K33 Q3): CRITICAL fails, HIGH with a "
          "fixed version fails; the rest is reported only.", file=out)
    return max(status, license_gate(results, approved_licenses, out))


def strong_copyleft(name):
    """GPL without the Classpath exception (DEC-013 K33 Q4); LGPL and AGPL are not matched here."""
    lowered = name.lower()
    return lowered.startswith("gpl") and "classpath" not in lowered


def disallowed(found):
    return (found.get("Category") or "").lower() == "forbidden" or strong_copyleft(found.get("Name", ""))


def license_gate(results, approved, out):
    """DEC-008 Q7, DEC-013 K33 Q4: a package whose every license is forbidden or strong copyleft fails
    unless an exception accepts it."""
    licenses = collections.defaultdict(list)
    for result in results:
        for found in result.get("Licenses") or []:
            if found.get("PkgName"):
                licenses[(result.get("Target"), found["PkgName"])].append(found)
    counts = collections.Counter()
    used = set()
    status = 0
    for (target, package), found in sorted(licenses.items()):
        categories = {(f.get("Category") or "unknown").lower() for f in found}
        for category in categories:
            counts[category] += 1
        if not all(disallowed(f) for f in found):
            continue
        names = sorted({f.get("Name", "") for f in found})
        keys = [(target, package, name) for name in names]
        decisions = [approved.get(key) for key in keys]
        line = f"{target}: {package}: forbidden or strong copyleft license {' OR '.join(names)}"
        if all(decisions):
            used.update(keys)
            print(f"APPROVED {', '.join(sorted(set(decisions)))} {line}", file=out)
        else:
            status = 1
            print(f"BLOCKING {line}", file=out)
    for key in sorted(approved.keys() - used):
        print(f"UNUSED license exception, no matching finding: {' '.join(key)} ({approved[key]})", file=out)
    summary = ", ".join(f"{c} {counts[c]}" for c in CATEGORIES if counts[c]) or "none"
    print(f"Package licenses by category: {summary}. Gate (DEC-008 Q7, DEC-013 K33 Q4): a package with only forbidden "
          "or strong copyleft (GPL without the Classpath exception) licenses fails; the rest is reported only.",
          file=out)
    return status


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print("Usage: dependency-gate.py <trivy.json>", file=sys.stderr)
        sys.exit(2)
    sys.exit(gate(sys.argv[1]))
