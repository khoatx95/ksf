#!/usr/bin/env python3
"""Verify the Conftest policies (Rego unit tests) and scripts/check-policies.sh against temporary
services trees:
- empty and compliant trees (a Maven service with the shared Enforcer rules, a declared
  architecture matching its adapters and contracts);
- a missing registration, a non-kebab-case directory, schema violations in test-quality.json
  and architecture.json (DEC-003: Maven wrapper build command, known communication styles);
- an undeclared event contract, a Gradle build, a pom without the Enforcer, and a dependency
  on another service's artifact (DEC-003);
- a build without NullAway, a package without @NullMarked, a misnamed test class, and Hibernate
  schema changes in Spring configuration (DEC-004), and circular bean references (DEC-006);
- a MapStruct build without the unmapped-target policy, a missing or unknown pattern declaration,
  and a conditional pattern pair without, or with an unapproving, decision citation (DEC-005);
- integration tests (DEC-007): an undeclared detected capability, an unknown capability and an
  unconditional rule declared not applicable, a build without Failsafe or skipping it, and
  integration test code with unknown or misplaced rule tags, a commit rule in a test-managed
  transaction, a mocked own bean, an unpinned image and Thread.sleep; and a token validation
  rule verified with @WithMockUser and jwt() (DEC-008 Q3)."""
import json
import os
from pathlib import Path
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
conftest = subprocess.run(["python3", str(REPO / "scripts/tools.py"), "path", "conftest"],
                          text=True, capture_output=True, check=True).stdout.strip()
verify = subprocess.run([conftest, "verify", "--policy", str(REPO / "config/conftest/policy"), "--no-color"],
                        text=True, capture_output=True)
if verify.returncode != 0 or "0 failures" not in verify.stdout:
    raise AssertionError(f"Rego unit tests must pass:\n{verify.stdout}{verify.stderr}")

QUALITY = {"jacocoReports": ["target/site/jacoco/jacoco.xml"], "pitReports": ["target/pit-reports/mutations.xml"]}
ENFORCER = """
  <plugin>
    <groupId>org.apache.maven.plugins</groupId><artifactId>maven-enforcer-plugin</artifactId><version>3.7.0</version>
    <executions><execution><id>kbi-enforcer</id><goals><goal>enforce</goal></goals><configuration><rules>
      <externalRules><location>${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml</location></externalRules>
    </rules></configuration></execution></executions>
  </plugin>"""
# Versions through a property, as Spring Boot builds usually declare them (resolved by the inventory).
NULLAWAY = """
  <plugin>
    <groupId>org.apache.maven.plugins</groupId><artifactId>maven-compiler-plugin</artifactId>
    <configuration>
      <compilerArgs>
        <arg>-XDcompilePolicy=simple</arg><arg>--should-stop=ifError=FLOW</arg><arg>-XDaddTypeAnnotationsToSymbol=true</arg>
        <arg>-Werror</arg>
        <arg>-Xplugin:ErrorProne -Xep:NullAway:ERROR -XepOpt:NullAway:OnlyNullMarked=true -XepOpt:NullAway:JSpecifyMode=true</arg>
      </compilerArgs>
      <annotationProcessorPaths>
        <path><groupId>com.google.errorprone</groupId><artifactId>error_prone_core</artifactId><version>${error-prone.version}</version></path>
        <path><groupId>com.uber.nullaway</groupId><artifactId>nullaway</artifactId><version>0.14.4</version></path>
      </annotationProcessorPaths>
    </configuration>
  </plugin>"""
# Without Spring Boot's parent, the service declares Failsafe's goals itself (DEC-007 Q5).
FAILSAFE = """
  <plugin>
    <artifactId>maven-failsafe-plugin</artifactId>
    <executions><execution><goals><goal>integration-test</goal><goal>verify</goal></goals></execution></executions>
  </plugin>"""
JVM_CONFIG = "--add-exports jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED\n"


def pom(artifact, dependencies=(), enforcer=ENFORCER, nullaway=NULLAWAY, failsafe=FAILSAFE):
    declared = "".join(f"<dependency><groupId>com.kbi</groupId><artifactId>{d}</artifactId>"
                       "<version>1.0.0</version></dependency>" for d in dependencies)
    # The approved BOM as parent and Actuator for health endpoints (DEC-013 K11 Q1, Q4).
    return ('<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion>'
            "<parent><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-parent</artifactId>"
            "<version>4.2.0</version></parent>"
            f"<groupId>com.kbi</groupId><artifactId>{artifact}</artifactId><version>1.0.0</version>"
            "<properties><error-prone.version>2.53.0</error-prone.version></properties>"
            "<dependencies><dependency><groupId>org.springframework.boot</groupId>"
            f"<artifactId>spring-boot-starter-actuator</artifactId></dependency>{declared}</dependencies>"
            f"<build><plugins>{enforcer}{nullaway}{failsafe}</plugins></build></project>\n")


def write(path, content):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")


def java_service(root, name, files=("README.md", "architecture.json", "sonar.json"), quality=QUALITY,
                 communication=("request-response",), dependencies=(), enforcer=ENFORCER, nullaway=NULLAWAY):
    home = root / name
    for package, source in (("adapter/in/web", "Controller"), ("adapter/out/persistence", "Store")):
        write(home / f"src/main/java/com/example/{package}/{source}.java", f"class {source} {{}}\n")
        write(home / f"src/main/java/com/example/{package}/package-info.java",
              f"/** Package. */\n@NullMarked\npackage com.example.{package.replace('/', '.')};\n\n"
              "import org.jspecify.annotations.NullMarked;\n")
    write(home / ".mvn/jvm.config", JVM_CONFIG)
    write(home / "src/test/java/com/example/StoreTest.java",
          "class StoreTest { @org.junit.jupiter.api.Test void stores() {} }\n")
    write(home / "src/test/java/com/example/StoreIT.java", "class StoreIT { @Test void persists() {} }\n")
    write(home / "src/test/java/com/example/Fixtures.java", "class Fixtures { static String name() { return \"x\"; } }\n")
    write(home / "src/main/resources/application.yaml",
          "spring:\n  jpa:\n    hibernate:\n      ddl-auto: validate\n"
          "  lifecycle:\n    timeout-per-shutdown-phase: 20s\n"
          "server:\n  shutdown: graceful\n"
          "management:\n  endpoints:\n    web:\n      exposure:\n        include: health\n"
          "  endpoint:\n    health:\n      probes:\n        enabled: true\n"
          "logging:\n  structured:\n    format:\n      console: ecs\n---\n"
          "spring:\n  config:\n    activate:\n      on-profile: local\n  jpa.hibernate.ddl_auto: none\n")
    write(home / "src/test/resources/application-test.properties", "spring.jpa.hibernate.ddl-auto=create-drop\n")
    write(home / "api/openapi.yaml", "openapi: 3.0.3\n")
    write(home / "mvnw", "#!/bin/sh\n")
    write(home / ".mvn/wrapper/maven-wrapper.properties", "distributionType=only-script\n")
    write(home / "pom.xml", pom(name, dependencies, enforcer, nullaway))
    architecture = {"basePackage": "com.example", "buildCommand": ["./mvnw", "--batch-mode", "clean", "compile"],
                    "classDirectories": ["target/classes"], "communication": list(communication), "data": ["crud"],
                    "patterns": ["application/data-mapper", "resilience/timeout"]}
    for file in files:
        write(home / file, json.dumps(architecture) if file == "architecture.json" else "{}\n")
    if quality is not None:
        write(home / "test-quality.json", json.dumps(quality))
    capabilities = ["rest-api", "api-contract", "observability"] + (["messaging"] if "event-driven" in communication else [])
    write(home / "integration-tests.json", json.dumps({"failsafeReports": ["target/failsafe-reports"],
                                                       "capabilities": capabilities}))
    return home


def check(root, expected_status, expected=()):
    result = subprocess.run([str(REPO / "scripts/check-policies.sh"), str(root)], text=True, capture_output=True,
                            env={**os.environ, "POLICY_REPORT_DIR": str(root.parent / f"{root.name}-report")})
    output = result.stdout + result.stderr
    if result.returncode != expected_status:
        raise AssertionError(f"Expected {expected_status}, got {result.returncode}\n{output}")
    for text in expected:
        if text not in output:
            raise AssertionError(f"Missing '{text}' in:\n{output}")


with tempfile.TemporaryDirectory(prefix="kbi policies ") as temporary:
    base = Path(temporary)
    empty = base / "empty"
    empty.mkdir()
    check(empty, 0)

    compliant = base / "compliant"
    java_service(compliant, "orders")
    java_service(compliant, "billing")
    write(compliant / "orders/target/classes/api/stale.yaml", "asyncapi: 3.0.0\n")
    (compliant / "docs-site").mkdir()
    check(compliant, 0)

    missing = base / "missing"
    java_service(missing, "orders", files=("README.md", "architecture.json"))
    check(missing, 1, ("services/orders: Java application must have sonar.json",))

    naming = base / "naming"
    (naming / "Order_Service").mkdir(parents=True)
    check(naming, 1, ("application directory names are lowercase kebab-case",))

    schema = base / "schema"
    java_service(schema, "orders", quality={"jacocoReports": [], "pitReports": ["x.xml"], "coverage": 1})
    check(schema, 1, ("test-quality.json",))

    declaration = base / "declaration"
    home = java_service(declaration, "orders", communication=("request-response", "grpc"))
    architecture = json.loads((home / "architecture.json").read_text())
    write(home / "architecture.json", json.dumps({**architecture, "buildCommand": ["./gradlew", "classes"]}))
    check(declaration, 1, ("architecture.json", "'./mvnw' was expected", "'grpc' is not one of"))

    events = base / "events"
    home = java_service(events, "orders")
    write(home / "src/main/java/com/example/adapter/out/messaging/Publisher.java", "class Publisher {}\n")
    write(home / "api/events.yaml", "asyncapi: 3.0.0\n")
    check(events, 1, ('adapter.out.messaging requires "event-driven"',
                      'an AsyncAPI contract under api/ requires "event-driven"'))

    gradle = base / "gradle"
    home = java_service(gradle, "orders", enforcer="")
    write(home / "build.gradle.kts", "plugins { java }\n")
    check(gradle, 1, ("build.gradle.kts: Java applications build with Maven",
                      "pom.xml does not declare maven-enforcer-plugin"))

    coupled = base / "coupled"
    java_service(coupled, "orders", dependencies=("billing",))
    java_service(coupled, "billing")
    check(coupled, 1, ("services/orders: pom.xml depends on com.kbi:billing, an artifact of services/billing",))

    null_safety = base / "null-safety"
    home = java_service(null_safety, "orders", nullaway="")
    (home / ".mvn/jvm.config").unlink()
    write(home / "src/main/java/com/example/domain/Order.java", "class Order {}\n")
    check(null_safety, 1, ("services/orders: pom.xml does not configure maven-compiler-plugin: Error Prone and NullAway",
                           ".mvn/jvm.config must contain --add-exports",
                           "src/main/java/com/example/domain/package-info.java must annotate package "
                           "com.example.domain with @NullMarked"))

    weakened = base / "weakened"
    java_service(weakened, "orders", nullaway=NULLAWAY.replace("-XepOpt:NullAway:JSpecifyMode=true", "-Xep:NullAway:WARN"))
    check(weakened, 1, ("must pass -XepOpt:NullAway:JSpecifyMode=true to -Xplugin:ErrorProne",))

    tests = base / "tests"
    home = java_service(tests, "orders")
    write(home / "src/test/java/com/example/OrderTests.java", "class OrderTests { @Test void a() {} }\n")
    write(home / "src/test/java/com/example/RepositoryContract.java",
          "public abstract class RepositoryContract { @Test void b() {} }\n")
    check(tests, 1, ("src/test/java/com/example/OrderTests.java declares JUnit tests; name the class *Test",))

    schema_changes = base / "schema-changes"
    home = java_service(schema_changes, "orders")
    write(home / "src/main/resources/application-local.yml",
          "spring:\n  jpa:\n    hibernate:\n      ddl-auto: update\n  main:\n    allow-circular-references: true\n")
    write(home / "module/src/main/resources/application.properties",
          "spring.jpa.properties.hibernate.hbm2ddl.auto=create\n")
    check(schema_changes, 1, ("spring.jpa.hibernate.ddl-auto = update: only migrations change the schema",
                              "spring.jpa.properties.hibernate.hbm2ddl.auto = create",
                              "spring.main.allow-circular-references = true: circular bean references must stay disabled"))

    mapstruct = base / "mapstruct"
    home = java_service(mapstruct, "orders")
    write(home / "mapping/pom.xml", pom("orders-mapping").replace(
        "<dependencies>", "<dependencies><dependency><groupId>org.mapstruct</groupId>"
        "<artifactId>mapstruct-processor</artifactId><version>1.6.3</version><scope>provided</scope></dependency>"))
    check(mapstruct, 1, ("services/orders: mapping/pom.xml runs the MapStruct processor, so this pom or the root pom "
                         "must pass -Amapstruct.unmappedTargetPolicy=ERROR",))
    write(home / "pom.xml", pom("orders").replace(
        "<arg>-XDcompilePolicy=simple</arg>", "<arg>-XDcompilePolicy=simple</arg><arg>-Amapstruct.unmappedTargetPolicy=ERROR</arg>"))
    check(mapstruct, 0)

    patterns = base / "patterns"
    home = java_service(patterns, "orders")
    architecture = json.loads((home / "architecture.json").read_text())
    write(home / "architecture.json", json.dumps({key: value for key, value in architecture.items() if key != "patterns"}))
    check(patterns, 1, ("architecture.json", "'patterns' is a required property"))
    write(home / "architecture.json", json.dumps({**architecture, "patterns": [
        "resilience/retry", "resilience/circuit-breaker", "resilience/retries"]}))
    check(patterns, 1, ("declares the unknown pattern resilience/retries",
                        "the declared patterns Retry / Circuit Breaker have the conditional relationship PAT-016"))
    # A decided record that does not record this service's scope does not approve the pair.
    write(home / "architecture.json", json.dumps({**architecture, "patterns": ["resilience/retry", "resilience/circuit-breaker"],
                                                  "patternDecisions": [{"relationship": "PAT-016", "decision":
                                                      "knowledge/decisions/DEC-005-pattern-enforcement.md"}]}))
    check(patterns, 1, ("patternDecisions for PAT-016 does not approve it: knowledge/decisions/DEC-005-pattern-enforcement.md "
                        'has no pattern-decision block {"service": "orders", "relationship": "PAT-016"}',))

    integration = base / "integration"
    home = java_service(integration, "orders")
    write(home / "integration-tests.json", json.dumps({"failsafeReports": ["target/failsafe-reports"],
                                                       "capabilities": ["api-contract", "kafka"],
                                                       "notApplicable": {"START-001": "Not needed"}}))
    write(home / "pom.xml", pom("orders", failsafe="").replace(
        "<properties>", "<properties><skipITs>true</skipITs>"))
    write(home / "src/test/java/com/example/OrderIT.java", """package com.example;

import com.example.adapter.out.persistence.Store;
import java.time.Clock;

@SpringBootTest
class OrderIT {
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres");
    @MockitoBean Store store;
    @MockitoBean Clock clock;

    @Test @Tag("API-999") void unknown() { }

    @Test @Transactional @Tag("TX-001") void commits() throws Exception { Thread.sleep(100); }
}
""")
    write(home / "src/test/java/com/example/TokenIT.java", """package com.example;

class TokenIT {
    @Test @Tag("AUTHN-02") @WithMockUser
    void rejectsForgedSignature() throws Exception { mvc.perform(get("/orders").with(jwt())); }
}
""")
    write(home / "src/test/java/com/example/StoreTest.java",
          "class StoreTest { @org.junit.jupiter.api.Test @Tag(\"DB-001\") void stores() {} }\n")
    check(integration, 1, (
        "services/orders: integration-tests.json must declare capability rest-api, shown by communication "
        "request-response, adapter.in.web (DEC-007 Q2)",
        "'kafka' is not one of",
        "integration-tests.json unknown capability 'kafka' (DEC-007)",
        "integration-tests.json notApplicable cannot exempt START-001: it applies always",
        "services/orders: pom.xml does not declare maven-failsafe-plugin in build/plugins (DEC-007 Q5)",
        "OrderIT.java tags unknown integration or security rule API-999",
        "TokenIT.java verifies token validation rule AUTHN-02 but uses @WithMockUser, jwt(), which skip token "
        "decoding",
        "StoreTest.java tags integration rule DB-001 outside an *IT class",
        "com.example.OrderIT.commits verifies TX-001 inside a test-managed transaction",
        "OrderIT.java replaces the service's own bean com.example.adapter.out.persistence.Store with a mock",
        'OrderIT.java uses container image "postgres" without a pinned version',
        "OrderIT.java calls Thread.sleep"))
    facts = json.loads((integration.parent / "integration-report/services-inventory.json").read_text())
    mocked = [t for f in facts["services"][0]["testCode"] for t in f["mockedOwnTypes"]]
    if mocked != ["com.example.adapter.out.persistence.Store"]:
        raise AssertionError(f"Only the service's own types count as mocked own beans (Clock may be replaced): {mocked}")
    write(home / "pom.xml", pom("orders").replace("<properties>", "<properties><skipITs>true</skipITs>"))
    check(integration, 1, ("pom.xml must not skip integration tests or ignore their failures: property skipITs=true",))

    # DEC-013 K11 Q1, Q2, Q4, Q13c: approved parent, Actuator settings, ECS logs and profile files.
    operations = base / "operations"
    home = java_service(operations, "orders")
    write(home / "pom.xml", (home / "pom.xml").read_text().replace("<version>4.2.0</version></parent>",
                                                                     "<version>4.1.3</version></parent>"))
    write(home / "src/main/resources/application-prod.yaml", "server:\n  port: 8080\n")
    write(home / "src/main/resources/application.yaml",
          (home / "src/main/resources/application.yaml").read_text()
          .replace("include: health", "include: '*'").replace("console: ecs", "console: logstash")
          .replace("timeout-per-shutdown-phase: 20s", "timeout-per-shutdown-phase: 1m"))
    check(operations, 1, ("the approved BOM", "application-prod.yaml: only application-local profile files",
                          "management.endpoints.web.exposure.include to health",
                          "logging.structured.format.console to ecs",
                          "spring.lifecycle.timeout-per-shutdown-phase to a duration of at most 20s"))

print("Policy checks passed: Rego unit tests, empty and compliant trees, a missing registration, directory naming, "
      "test-quality.json and architecture.json schema violations, an undeclared event contract and messaging adapter, "
      "a Gradle build without the Enforcer, a dependency on another service's artifact, a build without NullAway, "
      "an unmarked package, a misnamed test class, Hibernate schema changes and circular bean references, MapStruct without the unmapped-target "
      "policy, missing and unknown pattern declarations, conditional pattern pairs without an approving decision, and "
      "integration test declarations, Failsafe configuration and integration test code (DEC-007), and a token "
      "validation test with decoder-skipping shortcuts (DEC-008), and the parent BOM, profile files and Actuator and log "
      "settings (DEC-013 K11).")
