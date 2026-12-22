#!/usr/bin/env python3
"""Verify the shared Maven Enforcer rules (config/maven/enforcer-rules.xml, DEC-003 Q4).

A temporary repository copies the rules file to config/maven/ and builds a service under
services/demo/ with a .mvn/ directory, as a real service is laid out, so the
${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml location resolves:
- release dependencies that converge pass;
- a SNAPSHOT dependency fails (requireReleaseDeps);
- two versions of one dependency fail (dependencyConvergence);
- banned dependencies fail, directly or transitively, unless the service pom excludes them
  (bannedDependencies, DEC-006 Q6);
- a repository or plugin repository other than Maven Central fails (requireNoRepositories,
  DEC-013 K1);
- a missing rules file fails instead of enforcing nothing.
The Java version rule ([21,)) passes on the JDK 21 used here; a failing JDK is not exercised.
Needs Maven on PATH and network access to Maven Central.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
LOCATION = "${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml"


def pom(dependencies, location=LOCATION, exclusions="", repositories=""):
    declared = "".join(f"<dependency><groupId>{g}</groupId><artifactId>{a}</artifactId><version>{v}</version>"
                       f"{exclusions}</dependency>" for g, a, v in dependencies)
    return f"""<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.example</groupId><artifactId>demo</artifactId><version>1.0.0</version>
  <dependencies>{declared}</dependencies>{repositories}
  <build><plugins><plugin>
    <groupId>org.apache.maven.plugins</groupId><artifactId>maven-enforcer-plugin</artifactId><version>3.7.0</version>
    <executions><execution><id>kbi-enforcer</id><goals><goal>enforce</goal></goals><configuration><rules>
      <externalRules><location>{location}</location></externalRules>
    </rules></configuration></execution></executions>
  </plugin></plugins></build>
</project>
"""


def build(service, content, expected_status, expected=()):
    (service / "pom.xml").write_text(content, encoding="utf-8")
    result = subprocess.run(["mvn", "--batch-mode", "--no-transfer-progress", "validate"], cwd=service,
                            text=True, capture_output=True)
    output = result.stdout + result.stderr
    if (result.returncode == 0) != (expected_status == 0) or any(text not in output for text in expected):
        raise AssertionError(f"Expected status {expected_status} with {expected}, got {result.returncode}:\n"
                             + output[-4000:])


if shutil.which("mvn") is None:
    raise SystemExit("Maven (mvn) is required on PATH")

LANG = ("org.apache.commons", "commons-lang3", "3.17.0")
with tempfile.TemporaryDirectory(prefix="kbi enforcer ") as temporary:
    root = Path(temporary)
    (root / "config/maven").mkdir(parents=True)
    shutil.copy(REPO / "config/maven/enforcer-rules.xml", root / "config/maven/enforcer-rules.xml")
    service = root / "services/demo"
    (service / ".mvn").mkdir(parents=True)

    build(service, pom([LANG]), 0, ("BUILD SUCCESS",))
    build(service, pom([LANG, ("com.example", "unreleased", "1.0.0-SNAPSHOT")]), 1,
          ("RequireReleaseDeps", "com.example:unreleased:jar:1.0.0-SNAPSHOT"))
    build(service, pom([("org.apache.httpcomponents", "httpclient", "4.5.13"),
                        ("org.apache.httpcomponents", "httpcore", "4.4.10")]), 1,
          ("DependencyConvergence", "org.apache.httpcomponents:httpcore"))
    build(service, pom([("junit", "junit", "4.13.2"), ("javax.servlet", "javax.servlet-api", "4.0.1")]), 1,
          ("BannedDependencies", "junit:junit:jar:4.13.2", "javax.servlet:javax.servlet-api:jar:4.0.1"))
    # slf4j-log4j12 depends on Log4j 1; excluding it in the service pom satisfies the rule.
    bridge = ("org.slf4j", "slf4j-log4j12", "1.7.30")
    build(service, pom([bridge]), 1, ("BannedDependencies", "log4j:log4j:jar:1.2.17"))
    build(service, pom([bridge], exclusions="<exclusions><exclusion><groupId>log4j</groupId>"
                       "<artifactId>log4j</artifactId></exclusion></exclusions>"), 0, ("BUILD SUCCESS",))
    # Embedded databases are banned in every scope, test scope included (DEC-013 K11 Q6).
    build(service, pom([("com.h2database", "h2", "2.4.240"), ("org.hsqldb", "hsqldb", "2.7.4")],
                       exclusions="<scope>test</scope>"), 1,
          ("BannedDependencies", "com.h2database:h2:jar:2.4.240", "org.hsqldb:hsqldb:jar:2.7.4"))
    # Spring Framework 7 (Spring Boot 4) depends on commons-logging 1.3, which stays allowed.
    build(service, pom([("org.springframework", "spring-core", "7.1.0")]), 0, ("BUILD SUCCESS",))
    # Only Maven Central, from the super POM (DEC-013 K1).
    other = "<id>other</id><url>https://repo.example.com/maven2</url>"
    build(service, pom([LANG], repositories=f"<repositories><repository>{other}</repository></repositories>"), 1,
          ("RequireNoRepositories", "other"))
    build(service, pom([LANG], repositories="<pluginRepositories><pluginRepository>" + other
                       + "</pluginRepository></pluginRepositories>"), 1, ("RequireNoRepositories", "other"))
    build(service, pom([LANG], LOCATION.replace("config/maven", "config/missing")), 1,
          ("Could not read descriptor",))

print("Maven Enforcer checks passed: shared rules loaded from the repository, converging release dependencies, "
      "a SNAPSHOT dependency, diverging versions, direct and transitive banned dependencies and test-scoped "
      "embedded databases rejected, an "
      "excluded banned dependency and Spring Framework 7 accepted, repositories other than Maven Central "
      "rejected, and a missing rules file failing.")
