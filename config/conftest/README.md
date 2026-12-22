# Policies and schemas: Conftest and JSON Schema

`./scripts/check-policies.sh [services-directory]` runs two kinds of check.

1. **Conftest 0.71.1.** It applies the Rego [policies](policy) to an inventory of
   `services/` built by `scripts/services-inventory.py`. For each directory, the
   inventory records:
   - its files, and whether it contains production Java;
   - its Maven wrapper and any Gradle files;
   - its `architecture.json`;
   - its OpenAPI and AsyncAPI contracts under `api/`;
   - its adapter groups;
   - its poms' Enforcer configuration, coordinates and dependencies;
   - each pom's compiler annotation processors and arguments, and `.mvn/jvm.config`;
   - its production packages and whether each is `@NullMarked`;
   - its test source files that declare JUnit tests;
   - whether each `patternDecisions` citation in `architecture.json` names a decided record
     that contains the service's scope.

   The inventory also carries the pattern IDs and relationships of the
   [pattern registry](../patterns/registry.json), and the capabilities and rules of the
   [integration test catalog](../standards/integration-tests.json) together with the
   behavioral and token rules of the [security gate catalog](../standards/security-gates.json).

   The policies:

   | Policy | Requires |
   |---|---|
   | [services.rego](policy/services.rego) | `README.md`, `pom.xml`, `mvnw`, `architecture.json`, `sonar.json`, `test-quality.json` and `integration-tests.json` for every Java application ([services instructions](../../services/AGENTS.md), DEC-001, DEC-003); lowercase kebab-case directory names |
   | [architecture.rego](policy/architecture.rego) | The declared `communication` and `data` agree with contracts and adapters (DEC-003 Q2) |
   | [build.rego](policy/build.rego) | The Maven wrapper, no Gradle files, the shared Enforcer rules in the root pom, and no dependency on another service's artifacts (DEC-003 Q4, [Maven guide](../maven/README.md)) |
   | [standards.rego](policy/standards.rego) | Error Prone and NullAway in the root pom, `.mvn/jvm.config`, `@NullMarked` on every production package, and test classes with JUnit tests named `*Test` or `*IT` (DEC-004 Q2, Q5) |
   | [patterns.rego](policy/patterns.rego) | A MapStruct build passes `-Amapstruct.unmappedTargetPolicy=ERROR` (DEC-005 Q4). Declared `patterns` exist in the registry; two declared patterns with a mutually exclusive, conflicting, conditional or redundant relationship cite a decided record in `patternDecisions`; no stale citations; Event Sourcing and `data: event-sourcing` agree (DEC-005 Q5, [pattern verification](../../knowledge/patterns/13-pattern-verification.md)) |
   | [integration.rego](policy/integration.rego) | `integration-tests.json` declares every capability the build, code and declarations show, exempts only conditional rules and waives others only through a decided record; the root pom declares `maven-failsafe-plugin` with the `integration-test` and `verify` goals (or inherits them from `spring-boot-starter-parent`) and skips nothing; rule tags name catalog rules and sit on `*IT` classes; commit and rollback rules are not verified in a test-managed transaction; `*IT` classes mock none of the service's own beans and never call `Thread.sleep`; Testcontainers images are pinned (DEC-007, [integration tests](../../knowledge/standards/15-integration-tests.md)). Security rule tags count like integration rule tags; an `*IT` class tagged with a token validation rule uses no `jwt()`, `opaqueToken()`, `mockJwt()`, `mockOpaqueToken()`, `@WithMockUser`, `@WithUserDetails` or mocked token decoder (DEC-008 Q3, [security gates](../../knowledge/standards/16-security-gates.md)). Test code is checked here, not by Semgrep, whose default ignore list skips test directories |
   | [operations.rego](policy/operations.rego) | Namespace `kbi.operations`: the root pom's parent is the approved BOM in [approved-bom.json](../maven/approved-bom.json) (DEC-013 K11 Q4); `spring-boot-starter-actuator` is a runtime dependency (Q1); `src/main/resources/application.yaml` (or `.yml`, `.properties`) exists; the only profile file is `application-local` (Q13c) |
   | [springsettings.rego](policy/springsettings.rego) | Namespace `kbi.springsettings`, Conftest with `--combine` over each service's configuration files: the default documents set `management.endpoints.web.exposure.include` to `health` only, `management.endpoint.health.probes.enabled` to `true` (DEC-013 K11 Q1), `logging.structured.format.console` to `ecs` (Q2), and `server.shutdown` to `graceful` with `spring.lifecycle.timeout-per-shutdown-phase` at most `20s`, inside the 30 seconds that `compose.rego` gives a container to stop (STD-REL-07, DEC-013 K28 Q2) |
   | [config.rego](policy/config.rego) | In every `application*.yml`, `.yaml` and `.properties` under `src/main/resources`: Hibernate and JPA may at most validate the schema (DEC-004 Q3, STC-029), and `spring.main.allow-circular-references` is never `true` (DEC-006 Q4, ARCH-CYCLE-004). Conftest parses these files itself, in namespace `kbi.config` |
   | [prd.rego](policy/prd.rego) | Namespace `kbi.prd`, invoked by `scripts/check-prd.py` ([PRD guide](../prd/README.md)): unique PRD IDs, H1 and section order, requirement ID uniqueness, FR-to-AC traceability, measurable NFRs, lifecycle and security-review gates, and linked decisions/contracts |
2. **check-jsonschema 0.40.0.** It validates:
   - every `services/*/test-quality.json` against
     [test-quality.schema.json](../schemas/test-quality.schema.json);
   - every `services/*/architecture.json` against
     [architecture.schema.json](../schemas/architecture.schema.json);
   - every `services/*/integration-tests.json` against
     [integration-tests.schema.json](../schemas/integration-tests.schema.json);
   - the [principle registry](../principles/registry.json), the
     [architecture registry](../architecture/registry.json), the
     [architecture test registry](../architecture/tests.json), the
     [standards registry](../standards/registry.json), the
     [pattern registry](../patterns/registry.json), the
     [integration test catalog](../standards/integration-tests.json) and the
     [security gate catalog](../standards/security-gates.json) against their schemas.

```sh
./scripts/check-policies.sh
python3 scripts/test-policies.py   # Rego unit tests (conftest verify) and runner cases
```

When you change a policy, add a case to its `*_test.rego` file that passes and one
that is denied. The shared compliant fixture is in `services_test.rego`.
