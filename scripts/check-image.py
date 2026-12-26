#!/usr/bin/env python3
"""Check the container image of each service with a Dockerfile (DEC-013 K24 Q1, SEC-14, STD-DEP-03).

For services/<name>/Dockerfile, and services/<name>/<part>/Dockerfile of an image that is released with
the service, called <name>-<part> here:
1. builds the image from the repository root, unless --image names an existing one;
2. runs container-structure-test with the container-structure-test.yaml beside the Dockerfile;
3. scans the image's operating-system packages with Trivy and applies scripts/dependency-gate.py,
   the same gate as the dependency check. The Java libraries in the image come from the Maven
   build, which check-dependencies.sh already scans, so this scan covers what that one cannot see;
4. does the same with the Python packages of an image that has a requirements.txt beside its
   Dockerfile, and with their licenses, because no other check looks at them.

Usage: check-image.py [--image REF] [service...]
Exit codes: 0 every check passed, or no service has a Dockerfile (skip); 1 a check failed;
2 a usage, build or tool error.
"""
import argparse
import json
from pathlib import Path
import subprocess
import sys

REPO = Path(__file__).resolve().parents[1]
REPORTS = REPO / "build/reports/image"


def tool(name):
    return subprocess.run([sys.executable, str(REPO / "scripts/tools.py"), "path", name], text=True,
                          capture_output=True, check=True).stdout.strip()


def dockerfiles():
    """The Dockerfile of each image, by the name of the image."""
    root = REPO / "services"
    found = [*root.glob("*/Dockerfile"), *root.glob("*/*/Dockerfile")]
    return {"-".join(p.relative_to(root).parent.parts): p for p in sorted(found)}


def build(service):
    """Build the service's image for checking; returns its local tag."""
    tag = f"kbi-check/{service}:latest"
    subprocess.run(["docker", "build", "--quiet", "-f", str(dockerfiles()[service].relative_to(REPO)), "-t", tag, "."],
                   cwd=REPO, check=True, stdout=subprocess.DEVNULL)
    return tag


def check(service, image):
    """Run the structure test and the vulnerability scan; returns the failed check names."""
    failed = []
    print(f"{service}: {image}", flush=True)
    structure = dockerfiles()[service].parent / "container-structure-test.yaml"
    if not structure.is_file():
        print(f"  missing {structure.relative_to(REPO)}")
        failed.append("structure")
    elif subprocess.run([tool("container-structure-test"), "test", "--image", image, "--config", str(structure),
                         "--output", "text"], cwd=REPO).returncode != 0:
        failed.append("structure")
    if not passes_gate(service, image, "os", "vuln"):
        failed.append("vulnerabilities")
    if (dockerfiles()[service].parent / "requirements.txt").is_file() \
            and not passes_gate(service, image, "library", "vuln,license"):
        failed.append("Python packages")
    return failed


def passes_gate(service, image, packages, scanners):
    """Scan the packages of the kind, "os" or "library", and apply the dependency gate to them."""
    REPORTS.mkdir(parents=True, exist_ok=True)
    report = REPORTS / f"{service}-trivy{'' if packages == 'os' else '-' + packages}.json"
    scan = subprocess.run([tool("trivy"), "image", "--quiet", "--cache-dir", str(REPO / ".cache/trivy"),
                           "--pkg-types", packages, "--scanners", scanners, "--format", "json",
                           "--output", str(report), "--exit-code", "0", image], cwd=REPO)
    if scan.returncode != 0:
        print(f"  Trivy could not scan {image}")
        return False
    if packages == "library" and not any(result.get("Packages") or result.get("Licenses") for result in
                                         json.loads(report.read_text(encoding="utf-8")).get("Results") or []):
        print(f"  Trivy found no Python packages in {image}, though requirements.txt names some")
        return False
    return subprocess.run([sys.executable, str(REPO / "scripts/dependency-gate.py"), str(report)],
                          cwd=REPO).returncode == 0


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--image", help="check this image instead of building one (needs exactly one service)")
    parser.add_argument("services", nargs="*")
    args = parser.parse_args(argv)
    services = args.services or sorted(dockerfiles())
    if not services:
        print("SKIP: no service has a Dockerfile.")
        return 0
    if args.image and len(services) != 1:
        parser.error("--image needs exactly one service")
    failed = {}
    for service in services:
        if service not in dockerfiles():
            print(f"services/ has no Dockerfile of {service}")
            return 2
        try:
            image = args.image or build(service)
        except subprocess.CalledProcessError as error:
            print(f"{service}: image build failed ({error.returncode})")
            return 2
        if problems := check(service, image):
            failed[service] = problems
    for service, problems in failed.items():
        print(f"FAILED {service}: {', '.join(problems)}")
    print("Image checks passed." if not failed else f"{len(failed)} image(s) failed.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
