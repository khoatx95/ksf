#!/usr/bin/env python3
"""Verify scripts/check-sbom.py (DEC-013 K1) on fixture services in a temporary directory:
a complete SBOM passes; a missing SBOM, another format, an old specVersion, a wrong artifact,
a missing runtime dependency, a non-Maven package, another repository and a missing build fail.
"""
from pathlib import Path
import json
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
CHECK = REPO / "scripts/check-sbom.py"
POM = """<project><modelVersion>4.0.0</modelVersion>
<parent><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-parent</artifactId>
<version>4.2.0</version></parent><groupId>com.kbi</groupId><artifactId>demo</artifactId><version>1</version></project>
"""


def bom(**changes):
    base = {
        "bomFormat": "CycloneDX",
        "specVersion": "1.6",
        "metadata": {"component": {"name": "demo"}},
        "components": [
            {"name": "netty-codec", "version": "4.2.20.Final",
             "purl": "pkg:maven/io.netty/netty-codec@4.2.20.Final?type=jar"},
            {"name": "jspecify", "version": "1.0.0", "purl": "pkg:maven/org.jspecify/jspecify@1.0.0?type=jar"},
        ],
    }
    base.update(changes)
    return base


def run(name, content, jars=("netty-codec-4.2.20.Final.jar", "jspecify-1.0.0.jar"), expected=None):
    with tempfile.TemporaryDirectory(prefix="kbi sbom ") as temporary:
        service = Path(temporary) / "services/demo"
        service.mkdir(parents=True)
        (service / "pom.xml").write_text(POM, encoding="utf-8")
        if content is not None:
            path = service / "target/classes/META-INF/sbom/application.cdx.json"
            path.parent.mkdir(parents=True)
            path.write_text(json.dumps(content), encoding="utf-8")
        if jars is not None:
            (service / "target/dependency").mkdir(parents=True, exist_ok=True)
            for jar in jars:
                (service / "target/dependency" / jar).write_bytes(b"")
        result = subprocess.run([sys.executable, str(CHECK), str(service.parent)], text=True, capture_output=True)
        output = result.stdout + result.stderr
        if expected is None:
            if result.returncode != 0:
                raise AssertionError(f"{name}: expected success, got:\n{output}")
        elif result.returncode == 0 or expected not in output:
            raise AssertionError(f"{name}: expected failure with {expected!r}, got {result.returncode}:\n{output}")


run("complete", bom())
run("classifier jar", bom(), jars=("netty-codec-4.2.20.Final-linux-x86_64.jar", "jspecify-1.0.0.jar"))
run("missing SBOM", None, expected="no SBOM")
run("other format", bom(bomFormat="SPDX"), expected="bomFormat")
run("old specVersion", bom(specVersion="1.4"), expected="below 1.5")
run("wrong artifact", bom(metadata={"component": {"name": "other"}}), expected="metadata component")
run("missing dependency", bom(), jars=("netty-codec-4.2.20.Final.jar", "jspecify-1.0.0.jar", "extra-2.0.jar"),
    expected="extra-2.0.jar is missing")
run("non-Maven package", bom(components=[{"name": "left-pad", "version": "1", "purl": "pkg:npm/left-pad@1"}]),
    jars=(), expected="not a Maven package")
run("other repository", bom(components=[{"name": "x", "version": "1",
                                          "purl": "pkg:maven/a/x@1?repository_url=repo.example.com"}]),
    jars=(), expected="another repository")
run("not built", bom(), jars=None, expected="no runtime dependencies")
print("SBOM checks passed: a complete SBOM and classifier jars accepted; a missing SBOM, another format, an old "
      "specVersion, a wrong artifact, a missing runtime dependency, a non-Maven package, another repository and "
      "a missing build rejected.")
