#!/usr/bin/env python3
"""Verify the CycloneDX SBOM of every Java service (OWASP ASVS V15.1.2, DEC-013 K1).

Run after a build. For each services/<name>/pom.xml the build writes
target/classes/META-INF/sbom/application.cdx.json (cyclonedx-maven-plugin, configured by the
approved Spring Boot parent). The check fails when:
- the SBOM is missing, is not CycloneDX JSON, or has a specVersion below 1.5;
- its metadata does not name the service's artifact;
- a runtime dependency jar copied to target/dependency is not a component (incomplete inventory);
- a component's package URL is not a Maven package or names a repository other than Maven Central;
- a component lacks a name, version or package URL.
Signing and provenance wait for a release (SEC-16, DEC-013 K1).

Usage: python3 scripts/check-sbom.py [services-directory]
"""
from pathlib import Path
import json
import re
import sys

SBOM = Path("target/classes/META-INF/sbom/application.cdx.json")
DEPENDENCIES = Path("target/dependency")
MIN_SPEC = (1, 5)


def artifact_id(pom):
    text = re.sub(r"<parent>.*?</parent>", "", pom.read_text(encoding="utf-8"), flags=re.S)
    match = re.search(r"<artifactId>([^<]+)</artifactId>", text)
    return match.group(1).strip() if match else ""


def components(entries):
    for entry in entries or []:
        yield entry
        yield from components(entry.get("components"))


def check(service):
    label = service.name
    path = service / SBOM
    if not path.is_file():
        return [f"{label}: no SBOM at {SBOM}; build the service first"]
    try:
        bom = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as error:
        return [f"{label}: SBOM is not JSON: {error}"]
    errors = []
    if bom.get("bomFormat") != "CycloneDX":
        errors.append(f"{label}: bomFormat is {bom.get('bomFormat')!r}, expected 'CycloneDX'")
    try:
        spec = tuple(int(part) for part in str(bom.get("specVersion", "0")).split("."))
    except ValueError:
        spec = (0,)
    if spec < MIN_SPEC:
        errors.append(f"{label}: specVersion {bom.get('specVersion')!r} is below 1.5")
    expected = artifact_id(service / "pom.xml")
    named = bom.get("metadata", {}).get("component", {}).get("name")
    if named != expected:
        errors.append(f"{label}: metadata component is {named!r}, expected {expected!r}")
    listed = set()
    for component in components(bom.get("components")):
        name, version, purl = component.get("name"), component.get("version"), component.get("purl", "")
        if not name or not version or not purl:
            errors.append(f"{label}: component without name, version or purl: {component.get('bom-ref')}")
            continue
        if not purl.startswith("pkg:maven/"):
            errors.append(f"{label}: {name} {version} is not a Maven package: {purl}")
        if "repository_url=" in purl and "repository_url=repo.maven.apache.org" not in purl:
            errors.append(f"{label}: {name} {version} comes from another repository: {purl}")
        listed.add(f"{name}-{version}")
    jars = service / DEPENDENCIES
    if not jars.is_dir():
        errors.append(f"{label}: no runtime dependencies at {DEPENDENCIES}; build with process-classes or later")
        return errors
    for jar in sorted(jars.glob("*.jar")):
        stem = jar.stem
        if not any(stem == entry or stem.startswith(entry + "-") for entry in listed):
            errors.append(f"{label}: runtime dependency {jar.name} is missing from the SBOM")
    return errors


def main():
    root = Path(sys.argv[1] if len(sys.argv) > 1 else Path(__file__).resolve().parents[1] / "services")
    services = sorted(pom.parent for pom in root.glob("*/pom.xml"))
    errors = [error for service in services for error in check(service)]
    for error in errors:
        print(f"ERROR: {error}")
    if errors:
        return 1
    print(f"SBOMs complete: {len(services)} service(s), CycloneDX 1.5 or later, every runtime dependency listed, "
          "Maven Central only")
    return 0


if __name__ == "__main__":
    sys.exit(main())
