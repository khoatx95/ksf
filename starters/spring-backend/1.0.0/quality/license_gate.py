#!/usr/bin/env python3
"""Fail on a library whose every license is forbidden or strong copyleft (GPL without the Classpath
exception), from a Trivy license report. Locked by the factory.

Usage: license_gate.py <trivy.json>
"""
import collections
import json
import sys


def disallowed(found):
    name = found.get("Name", "").lower()
    strong_copyleft = name.startswith("gpl") and "classpath" not in name
    return (found.get("Category") or "").lower() == "forbidden" or strong_copyleft


def blocked(report):
    licenses = collections.defaultdict(list)
    for result in report.get("Results") or []:
        for found in result.get("Licenses") or []:
            if found.get("PkgName"):
                licenses[found["PkgName"]].append(found)
    return sorted(package for package, found in licenses.items() if all(map(disallowed, found)))


if __name__ == "__main__":
    with open(sys.argv[1], encoding="utf-8") as report:
        packages = blocked(json.load(report))
    for package in packages:
        print(f"BLOCKING {package}: forbidden or strong copyleft license")
    sys.exit(1 if packages else 0)
