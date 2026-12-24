#!/usr/bin/env python3
"""Prove the approved starter on a sample design (PRD-007 AC-002, AC-006; DEC-022).

The factory scaffolds the sample design of services/factory/src/test/resources/scaffold, and this
script then treats the result as the product it is:

1. it builds with every check of the sandbox;
2. its API tests fail because no route serves any operation yet;
3. with the sample implementation laid over it, the build and the API tests pass;
4. a seeded violation fails the build;
5. mutation testing kills mutants with the tests tagged with a rule (PIT with JUnit 6);
6. with --ci, the checks of the product's own CI pass too (Linux x86-64 only).

Needs Java 21 and Docker, for a throwaway PostgreSQL.

Usage: check-starter.py [--ci]
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET
import os

REPO = Path(__file__).resolve().parents[1]
FACTORY = REPO / "services/factory"
SAMPLE = FACTORY / "target/scaffold-sample"
IMPLEMENTATION = FACTORY / "src/test/resources/scaffold/implementation"
POSTGRES = "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73"
MAVEN = ["sh", "./mvnw", "--batch-mode", "--no-transfer-progress"]
API_TESTS = [*MAVEN, "-f", "api-tests/pom.xml", "verify"]
# A dependency of the domain on a framework, which the architecture test refuses.
VIOLATION = """package app.domain;

import org.springframework.http.HttpStatus;

/** Breaks the architecture on purpose. */
public final class Violation {

  private Violation() {}

  /** A framework type in the domain. */
  public static HttpStatus status() {
    return HttpStatus.OK;
  }
}
"""


def run(command, cwd, env=None, expect=0):
    print("+ " + " ".join(command), flush=True)
    result = subprocess.run(command, cwd=cwd, env=env, capture_output=True, text=True)
    output = result.stdout + result.stderr
    if (result.returncode == 0) != (expect == 0):
        print(output[-20000:])
        raise SystemExit(f"Expected {'success' if expect == 0 else 'failure'} of: {' '.join(command)}")
    return output


class Database:
    """A PostgreSQL container that exists only while the check runs."""

    def __enter__(self):
        self.name = f"kbi-starter-{uuid.uuid4().hex[:8]}"
        subprocess.run(["docker", "run", "--detach", "--rm", "--name", self.name, "--publish", "127.0.0.1::5432",
                        "--env", "POSTGRES_HOST_AUTH_METHOD=trust", POSTGRES], check=True, capture_output=True)
        try:
            port = subprocess.run(["docker", "port", self.name, "5432/tcp"], check=True, capture_output=True,
                                  text=True).stdout.splitlines()[0].rsplit(":", 1)[1]
            self.url = f"jdbc:postgresql://127.0.0.1:{port}/postgres"
            for _ in range(60):
                # Over TCP: the server that initializes the database listens on its socket only.
                ready = subprocess.run(["docker", "exec", self.name, "pg_isready", "-h", "127.0.0.1", "-U",
                                        "postgres"], capture_output=True)
                if ready.returncode == 0:
                    return self
                time.sleep(1)
            raise SystemExit("The database did not start")
        except BaseException:
            self.__exit__()
            raise

    def __exit__(self, *error):
        subprocess.run(["docker", "stop", self.name], capture_output=True)


def scaffold():
    shutil.rmtree(SAMPLE, ignore_errors=True)
    run([*MAVEN, "--quiet", "test", "-Dtest=ScaffoldSampleTest", "-Dsurefire.failIfNoSpecifiedTests=false"], FACTORY)
    if not (SAMPLE / "pom.xml").is_file():
        raise SystemExit("The factory wrote no sample project")


def commit(project, message):
    identity = ["-c", "user.name=check-starter", "-c", "user.email=check-starter@localhost"]
    run(["git", "add", "--all"], project)
    run(["git", *identity, "commit", "--quiet", "--message", message], project)


def killed_mutants(project):
    run([*MAVEN, "test-compile", "org.pitest:pitest-maven:1.30.2:mutationCoverage", "-DincludedGroups=BR-001"], project)
    mutations = ET.parse(project / "target/pit-reports/mutations.xml").getroot()
    return sum(1 for mutation in mutations if mutation.get("status") == "KILLED")


def check(project, database, with_ci):
    environment = os.environ | {"SPRING_DATASOURCE_URL": database.url, "SPRING_DATASOURCE_USERNAME": "postgres"}
    run(["git", "init", "--quiet"], project)
    commit(project, "chore: scaffold")

    run([*MAVEN, "verify"], project)
    print("PASS the scaffold builds with every check of the sandbox")

    output = run(API_TESTS, project, environment, expect=1)
    for operation in ("GET /v1/orders", "POST /v1/orders", "GET /v1/orders/{id}"):
        if f"No route serves {operation} yet" not in output:
            print(output[-20000:])
            raise SystemExit(f"The API tests did not fail for the missing route of {operation}")
    print("PASS the API tests fail because no behavior exists yet")

    for source_set in ("main", "test"):
        shutil.copytree(IMPLEMENTATION / source_set, project / "src" / source_set / "java", dirs_exist_ok=True)
    run([*MAVEN, "verify"], project)
    run(API_TESTS, project, environment)
    print("PASS an implementation of the contract passes the build and the API tests")

    violation = project / "src/main/java/app/domain/Violation.java"
    violation.write_text(VIOLATION, encoding="utf-8")
    output = run([*MAVEN, "verify"], project, expect=1)
    if "ArchitectureTest" not in output:
        print(output[-20000:])
        raise SystemExit("The seeded violation failed for another reason")
    violation.unlink()
    print("PASS a seeded violation fails the build")

    run([*MAVEN, "clean"], project)
    killed = killed_mutants(project)
    if killed == 0:
        raise SystemExit("The tagged tests killed no mutant: PIT does not work with this JUnit (DEC-022)")
    print(f"PASS the tests tagged BR-001 kill {killed} mutants")

    if with_ci:
        run([*MAVEN, "clean"], project)
        commit(project, "feat: implement the sample design")
        print(run(["sh", "quality/ci-checks.sh"], project)[-4000:])
        print("PASS the checks of the product's CI")


def main(argv):
    if argv[1:] not in ([], ["--ci"]):
        print("Usage: check-starter.py [--ci]", file=sys.stderr)
        return 2
    scaffold()
    with tempfile.TemporaryDirectory(prefix="kbi-starter-") as directory, Database() as database:
        project = Path(directory) / "product"
        shutil.copytree(SAMPLE, project)
        check(project, database, argv[1:] == ["--ci"])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
