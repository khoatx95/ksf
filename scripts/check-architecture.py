#!/usr/bin/env python3
"""Compile configured services and run the shared ArchUnit verification suite."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import prebuilt_services  # noqa: E402

REPO = Path(__file__).resolve().parents[1]


def production_sources(root):
    for directory, children, filenames in os.walk(root):
        children[:] = [name for name in children if name not in {"target", "build", ".git"}]
        path = Path(directory)
        if "/src/main/java/" in path.as_posix() + "/":
            yield from (path / name for name in filenames if name.endswith(".java"))


def configuration(service):
    path = service / "architecture.json"
    if not path.is_file():
        raise ValueError(f"{service.name}: Java application is missing architecture.json")
    config = json.loads(path.read_text())
    # communication, data and patterns declare the service's architecture (DEC-003, DEC-005); scripts/check-policies.sh
    # validates them. This runner needs only the registration keys.
    required = {"basePackage", "buildCommand", "classDirectories"}
    if not isinstance(config, dict) or not required <= set(config) <= required | {"communication", "data", "patterns", "patternDecisions"}:
        raise ValueError(f"{path}: expected basePackage, buildCommand, and classDirectories "
                         "(plus the communication, data and pattern declarations)")
    base = config["basePackage"]
    if not isinstance(base, str) or not re.fullmatch(r"[a-zA-Z_$][\w$]*(\.[a-zA-Z_$][\w$]*)+", base):
        raise ValueError(f"{path}: invalid basePackage")
    for key in ("buildCommand", "classDirectories"):
        values = config[key]
        if not isinstance(values, list) or not values or any(not isinstance(v, str) or not v for v in values):
            raise ValueError(f"{path}: {key} must be a nonempty string array")
    directories = []
    for value in config["classDirectories"]:
        directory = (service / value).resolve()
        if (Path(value).is_absolute() or directory == service.resolve()
                or not directory.is_relative_to(service.resolve())):
            raise ValueError(f"{path}: class directory must stay inside the application: {value}")
        if os.pathsep in str(directory):
            raise ValueError(f"{path}: class directory contains the classpath separator")
        if {"src", "test", "test-classes"}.intersection(directory.relative_to(service.resolve()).parts):
            raise ValueError(f"{path}: configure compiled production output, not sources or test classes")
        directories.append(directory)
    return base, config["buildCommand"], directories


def run(services_root):
    report = os.environ.get("ARCHUNIT_REPORT_FILE")
    if report:
        Path(report).resolve().unlink(missing_ok=True)
    if not services_root.is_dir():
        raise ValueError(f"Services directory does not exist: {services_root}")
    services = []
    sources = set(production_sources(services_root))
    covered = set()
    for service in sorted(services_root.iterdir()):
        if not service.is_dir():
            continue
        service_sources = {source for source in sources if source.is_relative_to(service)}
        if not service_sources and not (service / "architecture.json").exists():
            continue
        base, command, directories = configuration(service)
        for _, previous, _, _ in services:
            if base == previous or base.startswith(previous + ".") or previous.startswith(base + "."):
                raise ValueError(f"Service base packages overlap: {base}, {previous}")
        services.append((service, base, command, directories))
        covered.update(service_sources)
    if sources - covered:
        raise ValueError("Production Java must belong to an application with architecture.json")

    all_directories = []
    source_manifest = []
    for service, base, command, directories in services:
        built = prebuilt_services.started(service)
        if built is not None:
            # The pre-commit hook built this service from clean (DEC-009); its bytecode must be that build's.
            print(f"Reusing the hook's build of {service.name} for architecture verification", flush=True)
            for directory in directories:
                classes = sorted(directory.rglob("*.class")) if directory.is_dir() else []
                prebuilt_services.require_fresh(classes or [directory], built, f"{service.name} bytecode")
        else:
            print(f"Building {service.name} for architecture verification", flush=True)
            # A successful no-op/incremental build must not reuse stale bytecode.
            # Remove only class artifacts, never source files or whole directories.
            for directory in directories:
                if directory.exists():
                    for artifact in directory.rglob("*.class"):
                        artifact.unlink()
            subprocess.run(command, cwd=service, check=True)  # Argument array; no shell evaluation.
        for directory in directories:
            if not directory.resolve().is_relative_to(service.resolve()):
                raise ValueError(f"Build redirected production output outside application: {directory}")
            if not directory.is_dir() or not any(directory.rglob("*.class")):
                raise ValueError(f"Missing or empty production classes after build: {directory}")
        # Every standard Java module must be represented; do not silently omit a module.
        for source in sorted(production_sources(service)):
            java_root = next(parent for parent in source.parents
                             if parent.name == "java" and parent.parent.name == "main"
                             and parent.parent.parent.name == "src")
            module = java_root.parent.parent.parent
            if not any(directory.is_relative_to(module) for directory in directories):
                raise ValueError(f"No production class directory configured for module: {module}")
            if "\n" in str(source) or "\t" in str(source):
                raise ValueError(f"Unsupported source path in manifest: {source}")
            source_manifest.append(base + "\t" + str(source))
        all_directories.extend(directories)

    command = ["mvn", "--batch-mode", "--no-transfer-progress", "-f",
               str(REPO / "tools/archunit/pom.xml"), "verify"]
    if report:
        command.append("-Darchitecture.reportFile=" + str(Path(report).resolve()))
    if services:
        command += ["-Darchitecture.basePackages=" + ",".join(base for _, base, _, _ in services),
                    "-Darchitecture.classDirectories=" + os.pathsep.join(map(str, all_directories))]
    with tempfile.TemporaryDirectory(prefix="kbi-architecture-") as temporary:
        manifest = Path(temporary) / "sources.txt"
        manifest.write_text("\n".join(source_manifest), encoding="utf-8")
        if services:
            command.append("-Darchitecture.sourceManifest=" + str(manifest))
        subprocess.run(command, cwd=REPO, check=True)
    if not services:
        print("SKIP: No Java applications under services; ArchUnit rule regression tests passed.")
    else:
        print(f"ArchUnit passed for {len(services)} application(s).")
    print("Reports: tools/archunit/target/surefire-reports/")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("services_directory", nargs="?", type=Path, default=REPO / "services")
    args = parser.parse_args()
    try:
        run(args.services_directory.resolve())
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        print(f"Architecture verification failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
