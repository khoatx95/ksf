# Maven build rules

Java services build with Maven through the Maven wrapper
([DEC-003](../../knowledge/decisions/DEC-003-architecture-fitness-functions.md)). Each
service needs `pom.xml`, `mvnw` and `.mvn/wrapper/maven-wrapper.properties`; Gradle build
files are rejected until a new decision allows them. The `buildCommand` in
`architecture.json` starts with `./mvnw`.

## Shared Enforcer rules

[enforcer-rules.xml](enforcer-rules.xml) holds the rules every service build enforces:

| Rule | Requirement |
|---|---|
| `requireJavaVersion` `[21,)` | The JDK that CI and the ArchUnit verifier use |
| `requireReleaseDeps` | No SNAPSHOT dependencies |
| `dependencyConvergence` | One resolved version per dependency across all paths |
| `requireNoRepositories` | No repository or plugin repository in a pom: dependencies and plugins come only from Maven Central (OWASP ASVS V15.1.2, [DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K1) |
| `bannedDependencies` | No `junit:junit`, `log4j:log4j`, `javax.persistence`, `javax.servlet`, `javax.validation` or `javax.ws.rs`, also as transitive dependencies (ARCH-DEP-002, [DEC-006](../../knowledge/decisions/DEC-006-architecture-tests.md)). Exclude a banned transitive dependency in the service pom. `commons-logging` stays allowed, because Spring Framework 7 depends on it. Embedded databases (H2, HSQLDB, Derby) are banned in every scope, so integration tests use the production engine ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q6) |

Each service's root `pom.xml` loads them with maven-enforcer-plugin 3.7.0, in an
execution of the `enforce` goal in the default `validate` phase:

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-enforcer-plugin</artifactId>
  <version>3.7.0</version>
  <executions>
    <execution>
      <id>kbi-enforcer</id>
      <goals><goal>enforce</goal></goals>
      <configuration>
        <rules>
          <externalRules>
            <location>${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml</location>
          </externalRules>
        </rules>
      </configuration>
    </execution>
  </executions>
</plugin>
```

`maven.multiModuleProjectDirectory` is the service directory, the one that contains
`.mvn/`, so the location resolves for every module. A service may add stricter rules;
it may not skip the Enforcer or disable failures.
[build.rego](../conftest/policy/build.rego) checks the declaration, the wrapper, Gradle
files, and dependencies on another service's artifacts, which only the repository can see.
Every build command, including the one `scripts/check-architecture.sh` runs, passes the
`validate` phase and so runs the rules.

```sh
python3 scripts/test-maven-enforcer.py   # clean, SNAPSHOT, divergent versions, banned, missing rules file
./scripts/check-policies.sh              # the pom declarations
```

The test needs Maven and access to Maven Central. A standard Spring Boot 4.1.3 service
(web, JPA, actuator and test starters) passed these rules when they were adopted. A
Spring Boot 4.2.0 service (web, JPA, validation, actuator and test starters) passed them
with `bannedDependencies` on 2026-12-02. The approved parent is Spring Boot 4.2.1
([DEC-020](../../knowledge/decisions/DEC-020-factory-agent-access.md)); the `factory` service passed
the rules with it on 2026-12-22.
Add or remove a rule only with a decision.

## Null safety: Error Prone and NullAway

Every Java service compiles with Error Prone 2.53.0 and NullAway 0.14.4 in JSpecify
mode, as decided in
[DEC-004](../../knowledge/decisions/DEC-004-standards-enforcement.md) Q5. A possible
null dereference in a `@NullMarked` package fails compilation. Spring Framework 7 and
Spring Boot 4 annotate their APIs with JSpecify, so framework calls are checked too.

Set it up in three steps:

1. Copy [nullaway-compiler-plugin.xml](nullaway-compiler-plugin.xml) into the root
   `pom.xml` under `build/plugins`, or `pluginManagement`. The compiler plugin
   version comes from the Spring Boot parent or the service's own `pluginManagement`.
   Versions may be given through `${...}` properties of the root pom.
2. Copy [jvm.config](jvm.config) to the service's `.mvn/jvm.config`. Error Prone runs
   inside the Maven JVM and needs these `jdk.compiler` exports. Without them, the build
   fails with `IllegalAccessError`.
3. Add `org.jspecify:jspecify` (managed by Spring Boot). Annotate every production
   package in its `package-info.java`:

   ```java
   @NullMarked
   package com.example.orders.domain;

   import org.jspecify.annotations.NullMarked;
   ```

   Mark a value that may be absent `@Nullable`.

Error Prone's default checks run as well, and `-Werror` makes every warning, including
warning-level Error Prone findings, fail the build
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K22). A false positive is
suppressed with `@SuppressWarnings("CheckName")` on the one declaration it concerns, with a comment
that names the decision allowing it. `-XDaddTypeAnnotationsToSymbol=true` is required on JDK 21.

[standards.rego](../conftest/policy/standards.rego) checks:

- the processor versions;
- the NullAway arguments, and that none weakens them (`-Xep:NullAway:WARN` or `OFF`,
  `-XepExcludedPaths`);
- `-Werror`, and that no option turns Error Prone's checks off (`-XepDisableAllChecks`,
  `-XepDisableAllWarnings`, `-XepAllErrorsAsWarnings`);
- the `jvm.config` export;
- the `@NullMarked` annotation of every production package.

```sh
python3 scripts/test-null-safety.py   # a nullable dereference and a default-check finding fail; jvm.config required
```

Limits:

- NullAway checks `@NullMarked` code only. Unannotated libraries are treated as
  returning non-null values.
- Reflection and serialization can still produce nulls at run time.

## SBOM

Every service declares `org.cyclonedx:cyclonedx-maven-plugin` without a version. The approved
Spring Boot parent pins it and writes a CycloneDX JSON SBOM of the runtime dependencies to
`target/classes/META-INF/sbom/application.cdx.json`. `scripts/check-sbom.py` fails a service
whose SBOM is missing, not CycloneDX 1.5 or later, or lacks a runtime dependency, and CI keeps
the SBOMs as artifacts (SEC-16, [DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records)
K1). Signing and provenance wait for a release.
