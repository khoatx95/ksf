#!/usr/bin/env python3
"""Verify the null-safety and Error Prone build configuration (DEC-004 Q5, DEC-013 K22) with real Maven builds.

A service under a temporary services/ tree uses config/maven/nullaway-compiler-plugin.xml in its
pom.xml and config/maven/jvm.config as its .mvn/jvm.config, as the Maven guide prescribes:
- a @NullMarked package that dereferences a @Nullable field fails compilation with [NullAway];
- the same code with a null check compiles;
- code outside @NullMarked packages is not analyzed (OnlyNullMarked);
- a warning-level finding of Error Prone's default checks fails the build (-Werror, DEC-013 K22);
- without .mvn/jvm.config, Error Prone cannot start and the build fails rather than skipping the
  analysis.
The pom passes scripts/services-inventory.py and the Conftest policies' NullAway checks.
Needs JDK 21, Maven on PATH and access to Maven Central.
"""
import json
from pathlib import Path
import shutil
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
FRAGMENT = (REPO / "config/maven/nullaway-compiler-plugin.xml").read_text(encoding="utf-8")
POM = f"""<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.example</groupId><artifactId>demo</artifactId><version>1.0.0</version>
  <properties>
    <maven.compiler.release>21</maven.compiler.release>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
  </properties>
  <dependencies>
    <dependency><groupId>org.jspecify</groupId><artifactId>jspecify</artifactId><version>1.0.0</version></dependency>
  </dependencies>
  <build>
    <pluginManagement><plugins><plugin>
      <groupId>org.apache.maven.plugins</groupId><artifactId>maven-compiler-plugin</artifactId><version>3.14.1</version>
    </plugin></plugins></pluginManagement>
    <plugins>{FRAGMENT[FRAGMENT.index("<plugin>"):]}</plugins>
  </build>
</project>
"""
UNSAFE = "int length() { return name.length(); }"
SAFE = "int length() { String n = name; return n == null ? 0 : n.length(); }"
# Error Prone's OperatorPrecedence is a warning-level default check; -Werror makes it fail the build.
UNCLEAR = SAFE + " boolean clear(boolean a, boolean b, boolean c) { return a || b && c; }"


def source(package, body):
    return (f"package {package};\nimport org.jspecify.annotations.Nullable;\n"
            f"public class Greeter {{\n  @Nullable String name;\n  {body}\n}}\n")


def build(service, expected_status, expected=()):
    shutil.rmtree(service / "target", ignore_errors=True)
    result = subprocess.run(["mvn", "--batch-mode", "--no-transfer-progress", "compile"], cwd=service,
                            text=True, capture_output=True)
    output = result.stdout + result.stderr
    if (result.returncode == 0) != (expected_status == 0) or any(text not in output for text in expected):
        raise AssertionError(f"Expected status {expected_status} with {expected}, got {result.returncode}:\n"
                             + output[-4000:])


if shutil.which("mvn") is None:
    raise SystemExit("Maven (mvn) is required on PATH")

with tempfile.TemporaryDirectory(prefix="kbi nullaway ") as temporary:
    services = Path(temporary) / "services"
    service = services / "demo"
    marked = service / "src/main/java/com/example/demo"
    marked.mkdir(parents=True)
    (service / ".mvn").mkdir()
    shutil.copy(REPO / "config/maven/jvm.config", service / ".mvn/jvm.config")
    (service / "pom.xml").write_text(POM, encoding="utf-8")
    (marked / "package-info.java").write_text(
        "@NullMarked\npackage com.example.demo;\n\nimport org.jspecify.annotations.NullMarked;\n")

    (marked / "Greeter.java").write_text(source("com.example.demo", UNSAFE))
    build(service, 1, ("[NullAway] dereferenced expression 'name' is @Nullable",))
    (marked / "Greeter.java").write_text(source("com.example.demo", UNCLEAR))
    build(service, 1, ("[OperatorPrecedence]",))
    (marked / "Greeter.java").write_text(source("com.example.demo", SAFE))
    build(service, 0, ("BUILD SUCCESS",))

    unmarked = service / "src/main/java/com/example/legacy"
    unmarked.mkdir(parents=True)
    (unmarked / "Greeter.java").write_text(source("com.example.legacy", UNSAFE))
    build(service, 0, ("BUILD SUCCESS",))
    shutil.rmtree(unmarked)

    facts = json.loads(subprocess.run(["python3", str(REPO / "scripts/services-inventory.py"), str(services)],
                                      text=True, capture_output=True, check=True).stdout)
    compiler = facts["services"][0]["maven"]["root"]["compiler"]
    if "com.uber.nullaway:nullaway:0.14.4" not in compiler["processorPaths"] \
            or not any(a.startswith("-Xplugin:ErrorProne") for a in compiler["compilerArgs"]):
        raise AssertionError(f"The inventory must see the NullAway configuration: {compiler}")
    conftest = subprocess.run(["python3", str(REPO / "scripts/tools.py"), "path", "conftest"], text=True,
                              capture_output=True, check=True).stdout.strip()
    inventory = Path(temporary) / "inventory.json"
    inventory.write_text(json.dumps(facts))
    policy = subprocess.run([conftest, "test", str(inventory), "--policy", str(REPO / "config/conftest/policy"),
                             "--namespace", "kbi.services", "--no-color", "--output", "json"],
                            text=True, capture_output=True)
    failures = [f["msg"] for r in json.loads(policy.stdout) for f in r.get("failures") or []]
    nullaway_failures = [m for m in failures if "NullAway" in m or "jvm.config" in m or "@NullMarked" in m]
    if nullaway_failures:
        raise AssertionError(f"The template must satisfy the NullAway policies: {nullaway_failures}")

    (service / ".mvn/jvm.config").unlink()
    build(service, 1, ("IllegalAccessError",))

print("Null-safety checks passed: the shared compiler fragment rejects a @Nullable dereference in a @NullMarked "
      "package and a warning-level Error Prone finding, accepts checked code, leaves unmarked packages alone, satisfies the policies, and fails without "
      ".mvn/jvm.config.")
