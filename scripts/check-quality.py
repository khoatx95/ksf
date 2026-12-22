#!/usr/bin/env python3
"""Run responsibility checks, prepare SonarQube inputs, and enforce the combined result."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

import prebuilt_services
from sonar_reports import external_issues, module_from

REPO = Path(__file__).resolve().parents[1]
ARCHITECTURE = module_from(REPO / "scripts/check-architecture.py")
REPORTS = Path("build/reports/sonarqube")


def property_value(value):
    # Properties are generated, never evaluated by a shell. Escape Java properties syntax.
    return str(value).replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace("=", "\\=").replace(":", "\\:")


def scope_exclusions(repo, sources):
    """Exclusion patterns that cover every file of the repository except the production sources.

    SonarQube Cloud's analysis scope ignores sonar.sources and sonar.inclusions and indexes the
    whole repository: tests, tooling, and deliberately insecure rule fixtures. Exclusions are the
    setting it honours. A directory without production sources is excluded as a whole; a file
    beside production sources is excluded by name.
    """
    keep = {source.relative_to(repo).as_posix() for source in sources}
    keep_directories = {parent.as_posix() for path in keep for parent in Path(path).parents} - {"."}
    patterns = []
    for directory, subdirectories, files in os.walk(repo):
        relative = Path(directory).relative_to(repo)
        for name in sorted(subdirectories):
            path = (relative / name).as_posix()
            if name != ".git" and path not in keep_directories:
                patterns.append(path + "/**")
        subdirectories[:] = sorted(name for name in subdirectories if (relative / name).as_posix() in keep_directories)
        patterns.extend(sorted(path for name in files if (path := (relative / name).as_posix()) not in keep))
    return patterns


def sonar_config(service):
    """The service's sonar.json: Java source level, dependency libraries, and coverage build (DEC-013 K18 Q4)."""
    config = json.loads((service / "sonar.json").read_text(encoding="utf-8"))
    if (not isinstance(config, dict) or set(config) != {"javaSource", "libraries", "coverage"}
            or not isinstance(config["javaSource"], str)
            or not re.fullmatch(r"[1-9][0-9]*", config["javaSource"])
            or not isinstance(config["libraries"], list)
            or any(not isinstance(item, str) or not item for item in config["libraries"])):
        raise ValueError(f"Invalid sonar.json in {service}: expected javaSource, libraries, and coverage")
    coverage = config["coverage"]
    if (not isinstance(coverage, dict) or set(coverage) != {"buildCommand", "jacocoReports"}
            or not isinstance(coverage["buildCommand"], list) or not coverage["buildCommand"]
            or any(not isinstance(item, str) or not item for item in coverage["buildCommand"])
            or not isinstance(coverage["jacocoReports"], list) or not coverage["jacocoReports"]
            or any(not isinstance(item, str) or not item or Path(item).is_absolute() or ".." in Path(item).parts
                   or "," in item for item in coverage["jacocoReports"])):
        raise ValueError(f"Invalid coverage in {service}/sonar.json: expected buildCommand and relative "
                         "jacocoReports inside the service")
    return config


def coverage_reports(repo, sources):
    """Run each service's coverage build and return its fresh JaCoCo XML reports (DEC-013 K18 Q4).

    The architecture build cleans the service, so coverage is built afterwards. A failed build or a
    missing or older report blocks publication, so a stale report never reaches the server.
    """
    reports = []
    for service in sorted({service for service in (repo / "services").iterdir()
                           if service.is_dir() and any(source.is_relative_to(service) for source in sources)}):
        coverage = sonar_config(service)["coverage"]
        started = prebuilt_services.started(service)
        if started is not None:
            print(f"Reusing the pre-commit hook's build of {service.name} for coverage (DEC-009)")
        else:
            started = time.time()
            if subprocess.run(coverage["buildCommand"], cwd=service).returncode != 0:
                raise ValueError(f"Coverage build failed in {service.relative_to(repo)}; no coverage was published")
        for name in coverage["jacocoReports"]:
            report = service / name
            if not report.is_file() or report.stat().st_mtime < started - 1:
                raise ValueError(f"Coverage report missing or stale after the build: {report.relative_to(repo)}")
            if not report.resolve().is_relative_to(service.resolve()):
                raise ValueError(f"Coverage report leaves {service}: {name}")
            reports.append(report.relative_to(repo).as_posix())
    return reports


def analysis_inputs(repo):
    sources = sorted(ARCHITECTURE.production_sources(repo / "services"))
    binaries, libraries, versions = set(), set(), set()
    covered = set()
    for service in sorted((repo / "services").iterdir()):
        if not service.is_dir():
            continue
        owned = {source for source in sources if source.is_relative_to(service)}
        if not owned:
            continue
        _, _, outputs = ARCHITECTURE.configuration(service)
        config = sonar_config(service)
        versions.add(config["javaSource"])
        for output in outputs:
            if not output.is_dir() or not any(output.rglob("*.class")):
                raise ValueError(f"Missing production bytecode: {output}")
            binaries.add(output.relative_to(repo).as_posix())
        for pattern in config["libraries"]:
            if Path(pattern).is_absolute() or ".." in Path(pattern).parts:
                raise ValueError(f"Library pattern must stay inside {service}: {pattern}")
            matches = sorted(service.glob(pattern))
            if not matches:
                raise ValueError(f"Dependency pattern matches no files: {service}/{pattern}")
            for jar in matches:
                if (not jar.resolve().is_relative_to(service.resolve()) or not jar.is_file()
                        or jar.suffix.lower() not in {".jar", ".zip"}):
                    raise ValueError(f"Invalid dependency archive: {jar}")
                libraries.add(jar.relative_to(repo).as_posix())
        covered.update(owned)
    if set(sources) != covered:
        raise ValueError("Production sources must belong to a configured application")
    if len(versions) != 1:
        raise ValueError("Repository analysis requires one common Java source level; configure all sonar.json files")
    scope = ",".join(source.relative_to(repo).as_posix() for source in sources)
    values = {
        "sonar.sources": scope,
        "sonar.inclusions": scope,
        "sonar.exclusions": ",".join(scope_exclusions(repo, sources)),
        "sonar.java.binaries": ",".join(sorted(binaries)),
        "sonar.java.libraries": ",".join(sorted(libraries)),
        "sonar.java.source": versions.pop(),
    }
    for path in [*sources, *[repo / p for p in binaries | libraries]]:
        if any(character in str(path) for character in (",", "\n", "\r")):
            raise ValueError(f"Unsupported path for scanner input: {path}")
        if not path.resolve().is_relative_to(repo):
            raise ValueError(f"Analysis input leaves repository: {path}")
    return sources, values


def reuse_hook_result(name, destinations):
    """Copy the reports of a check the pre-commit hook already ran in this run, and return its exit
    code; None when the check must run here (DEC-009)."""
    result = prebuilt_services.hook_result(name)
    if result is None or len(result[1]) != len(destinations):
        return None
    status, reports = result
    for report, destination in zip(reports, destinations):
        shutil.copyfile(report, destination)
    print(f"Reusing the pre-commit hook's {name} result (exit {status})")
    return status


def prepare(repo=REPO):
    destination = repo / REPORTS
    destination.mkdir(parents=True, exist_ok=True)
    for name in ("sonar-project.properties", "external-issues.json", "status.json", "architecture.xml"):
        (destination / name).unlink(missing_ok=True)
    if not any(ARCHITECTURE.production_sources(repo / "services")):
        status = {"skipped": True, "reason": "No production Java applications under services"}
        (destination / "status.json").write_text(json.dumps(status) + "\n")
        print("SKIP: " + status["reason"] + "; no SonarQube analysis was submitted.")
        return status

    env = dict(os.environ, ARCHUNIT_REPORT_FILE=str(destination / "architecture.xml"),
               PMD_REPORT_FILE=str(destination / "pmd.txt"))
    architecture = reuse_hook_result("architecture (ArchUnit)", [destination / "architecture.xml"])
    if architecture is None:
        architecture = subprocess.run([str(repo / "scripts/check-architecture.sh")], cwd=repo, env=env).returncode
    pmd = reuse_hook_result("structure (PMD)", [destination / "pmd.txt", destination / "pmd.xml"])
    if pmd is None:
        pmd = subprocess.run([str(repo / "scripts/check-structure.sh")], cwd=repo, env=env).returncode
    status = {"skipped": False, "architecture": architecture, "pmd": pmd}
    (destination / "status.json").write_text(json.dumps(status) + "\n")
    # Rule violations are publishable. Incomplete builds/reports or PMD processing errors are not.
    if pmd not in (0, 4):
        raise ValueError(f"PMD failed to produce a complete analysis (exit {pmd})")
    sources, properties = analysis_inputs(repo)
    report = external_issues(repo, sources, destination / "pmd.xml", destination / "architecture.xml")
    (destination / "external-issues.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    properties["sonar.coverage.jacoco.xmlReportPaths"] = ",".join(coverage_reports(repo, sources))
    properties["sonar.externalIssuesReportPaths"] = (REPORTS / "external-issues.json").as_posix()
    project_key = os.environ.get("SONAR_PROJECT_KEY", "kbi-software-factory")
    if not re.fullmatch(r"[\w.:-]+", project_key) or not re.search(r"[A-Za-z]", project_key):
        raise ValueError("Invalid SONAR_PROJECT_KEY")
    properties["sonar.projectKey"] = project_key
    organization = os.environ.get("SONAR_ORGANIZATION", "")
    if organization:
        if not re.fullmatch(r"[a-z0-9][a-z0-9_-]*", organization):
            raise ValueError("Invalid SONAR_ORGANIZATION")
        properties["sonar.organization"] = organization
    template = (repo / "config/sonarqube/sonar-project.properties").read_text(encoding="utf-8")
    (destination / "sonar-project.properties").write_text(
        template + "\n" + "\n".join(key + "=" + property_value(value) for key, value in properties.items()) + "\n",
        encoding="utf-8")
    print(f"Prepared {len(sources)} Java source(s), {len(report['issues'])} external finding(s). "
          f"PMD exit={pmd}, ArchUnit exit={architecture}. Preparation is not a passing quality gate.")
    return status


def scanner_command():
    """The pinned SonarScanner CLI jar from config/tools/tools.json, the version CI pins."""
    return ["java", "-jar", str(module_from(REPO / "scripts/tools.py").install_artifact("sonar-scanner"))]


def local_branch():
    """The checked-out branch, which names a local analysis on the server (DEC-013 K18 Q2); None when detached."""
    result = subprocess.run(["git", "-C", str(REPO), "symbolic-ref", "--short", "-q", "HEAD"], text=True,
                            capture_output=True)
    branch = result.stdout.strip() if result.returncode == 0 else ""
    return branch or None


def scan_command():
    """The scanner invocation. Outside CI, the analysis is published under the current branch, not main."""
    command = [*scanner_command(), "-Dproject.settings=" + str(REPORTS / "sonar-project.properties")]
    if os.environ.get("CI"):
        return command  # CI scanners detect the branch or pull request themselves.
    branch = local_branch()
    if not branch:
        raise ValueError("A local analysis is published under the checked-out branch, but HEAD is detached "
                         "(DEC-013 K18); check out a branch or run with --prepare")
    return [*command, "-Dsonar.branch.name=" + branch]


def is_cloud(url):
    """SonarQube Cloud (EU or US region) requires an organization key (DEC-013 K18)."""
    return re.fullmatch(r"https://(sonarcloud\.io|sonarqube\.us)/?", url.strip()) is not None


def verification_status(status):
    if status.get("skipped"):
        print("SKIP: Application quality verification was not run (empty source tree).")
        return 0
    return 0 if status["pmd"] == 0 and status["architecture"] == 0 else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--prepare", action="store_true", help="Prepare inputs; CI must scan and run --verify afterwards")
    mode.add_argument("--verify", action="store_true", help="Enforce saved PMD/ArchUnit results after the CI scan")
    args = parser.parse_args()
    try:
        if args.verify:
            return verification_status(json.loads((REPO / REPORTS / "status.json").read_text()))
        status = prepare()
        if args.prepare:
            if os.environ.get("GITHUB_OUTPUT"):
                with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
                    output.write("ready=" + str(not status["skipped"]).lower() + "\n")
            return 0
        local_status = verification_status(status)
        if status["skipped"]:
            return local_status
        if not os.environ.get("SONAR_HOST_URL") or not os.environ.get("SONAR_TOKEN"):
            raise ValueError("Set SONAR_HOST_URL and SONAR_TOKEN; see config/sonarqube/README.md")
        if is_cloud(os.environ["SONAR_HOST_URL"]) and not os.environ.get("SONAR_ORGANIZATION"):
            raise ValueError("SonarQube Cloud needs SONAR_ORGANIZATION; see config/sonarqube/README.md")
        scan = subprocess.run(scan_command(), cwd=REPO).returncode
        return 1 if scan or local_status else 0
    except (ValueError, OSError, KeyError, TypeError, ET.ParseError) as error:
        print(f"Centralized quality verification failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
