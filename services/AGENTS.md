# Instructions for application code

These instructions supplement the [root AGENTS.md](../AGENTS.md) for all files
under `services/`.

Before writing application code, read the
[canonical source structure and dependency rules](../knowledge/architecture/01-code-architecture.md),
the [application architecture](../knowledge/architecture/02-application-architecture.md),
and the knowledge required by the root workflow. Read any application-specific
instructions, README, build files, and applicable recorded decisions as well.

## Implementation requirements

- Keep each application in its own `services/<application-name>/` directory.
  For Java, preserve the documented `domain`, `application`, `adapter`, and
  `bootstrap` package responsibilities. Create only packages the work needs.
- Map each changed production class to its responsibility and allowed
  dependencies before implementation. Check package declarations as well as
  paths. Keep tests under `src/test/java` and generated code in build output.
- Keep the core independent of adapters and framework types. Inbound adapters
  call inbound ports; application services implement use cases and depend on
  outbound ports; outbound adapters implement those ports. Bootstrap owns
  implementation selection and wiring. Follow the full dependency table in the
  canonical document rather than inferring rules from directory names.
- Preserve another service's implementation and data boundaries. Use published
  APIs/events for cross-service interaction.
- When adding an application, document its base package, module layout, applicable
  standards, and reproducible build/test commands in its README. Add executable
  architecture tests to its build and CI as specified in the canonical document.
  Register each Java application with `architecture.json` using the shared
  [ArchUnit guide](../config/archunit/README.md), including every production
  module's compiled output. Include the repository architecture check in the
  application's verification workflow; do not duplicate the shared rules.
  Do not leave architecture verification as an unenforced TODO.
  Declare the service's `communication` styles and owned `data` architectures in
  `architecture.json`, and keep its OpenAPI and AsyncAPI contracts under `api/`
  ([architecture declaration](../knowledge/architecture/02-application-architecture.md#architecture-declaration)).
  Declare the cataloged patterns the service adopts in `architecture.json` `patterns`,
  and cite a decided record in `patternDecisions` for each combination that needs one
  ([pattern verification](../knowledge/patterns/13-pattern-verification.md#declaring-patterns)).
  Follow the [architecture test catalog](../knowledge/architecture/06-architecture-tests.md):
  controllers in `adapter.in.web`, listeners in `adapter.in.messaging`, producers in
  `adapter.out.messaging`, persistence in `adapter.out.persistence`, and Spring
  configuration and bean construction in `bootstrap`; name components by role
  (`*Controller`, `*UseCase`, `*Repository`, `*Entity`, `*Consumer`, `*Config`,
  `*Mapper`); declare transactions only in `adapter.out.persistence` or `bootstrap`;
  never use the `ApplicationContext` as a service locator or depend on banned libraries
  ([DEC-006](../knowledge/decisions/DEC-006-architecture-tests.md)).
  Keep persistence types in outbound adapters, implement every port in the layer that
  owns it, keep Spring singleton beans free of mutable fields, and, when using
  MapStruct, fail compilation on unmapped target fields
  ([DEC-005](../knowledge/decisions/DEC-005-pattern-enforcement.md)).
  Build with the Maven wrapper and load the shared Enforcer rules
  ([Maven guide](../config/maven/README.md)); never depend on another service's
  artifacts. Compile with Error Prone and NullAway, and annotate every production
  package `@NullMarked`
  ([null safety](../config/maven/README.md#null-safety-error-prone-and-nullaway)).
  Name test classes `*Test` (unit) or `*IT` (integration). Declare the service's
  capabilities in `integration-tests.json` and verify every rule they require with an
  `*IT` test tagged `@Tag("<RULE-ID>")` that runs in Failsafe and passes; list only
  conditional rules in `notApplicable`, with a reason. Integration tests use the real
  internal components (no mocked own beans), pinned container images, Awaitility instead
  of `Thread.sleep`, and no test-managed transaction for commit and rollback rules
  ([integration tests](../knowledge/standards/15-integration-tests.md),
  [DEC-007](../knowledge/decisions/DEC-007-integration-tests.md)). Verify the security rules
  of the declared capabilities the same way (`security`, `password-authentication` and
  `encryption` are added to the vocabulary); token validation tests send real signed
  tokens, not `jwt()` or `@WithMockUser`. Keep JWT libraries in `bootstrap` and
  `adapter.in.web`, cryptography in `adapter.out`, password encoder implementations and
  environment access in `bootstrap`, and security context changes in `bootstrap` and
  `adapter.in`. Never concatenate SQL, run commands or parse SpEL from input, use Java
  serialization, fix keys, use weak algorithms or disable TLS validation
  ([security gates](../knowledge/standards/16-security-gates.md),
  [DEC-008](../knowledge/decisions/DEC-008-security-quality-gates.md)). Only migrations change a
  database schema: never set `ddl-auto` to anything but `validate` or `none`
  ([DEC-004](../knowledge/decisions/DEC-004-standards-enforcement.md)).
  Follow the conventions decided after the first service
  ([DEC-013](../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11): use
  `spring-boot-starter-parent` at the approved version
  ([approved-bom.json](../config/maven/approved-bom.json)); add
  `spring-boot-starter-actuator`, expose only `health` with liveness and readiness probes,
  and write console logs in ECS (`logging.structured.format.console: ecs`); log ERROR for
  unexpected failures, WARN for handled degradation, INFO for lifecycle and audit events;
  keep the default transaction propagation; never use H2, HSQLDB or Derby, even in tests;
  bound every collection query (`Pageable`, `Limit`) and paginate collection endpoints with
  `limit` and `cursor`; declare `x-idempotency` on every POST; use no `@Profile` and no
  profile file other than `application-local`; give every pessimistic lock a
  `jakarta.persistence.lock.timeout` hint; and in migrations use snake_case names, the
  `pk_`/`uk_`/`fk_`/`ck_`/`ix_` prefixes, the audit columns `created_at`, `updated_at`,
  `created_by` and `updated_by`, and a `COMMENT ON` for every table and column
  ([SQL guide](../config/sql/README.md)). Relational-database services verify the IT-14
  concurrency rules.
  Add `sonar.json` with the Java source level and dependency archive paths using
  the [SonarQube guide](../config/sonarqube/README.md). Include every production
  module's dependencies in the analysis build; preserve PMD and ArchUnit checks
  alongside the centralized Quality Gate.
- Follow the root conflict workflow before implementing an unresolved exception.
  Do not bypass a finding by moving code out of the scanned source tree, disabling
  rules, or weakening a test.

## Required verification

Run the affected application's build, relevant behavior/contract tests, and
architecture tests. For production Java changes, also run from the repository root:

```sh
./scripts/check-structure.sh
./scripts/check-architecture.sh
```

If changing PMD configuration or its runner, also run:

```sh
python3 scripts/test-pmd.py
```

If changing ArchUnit rules, configuration, or its runner, also run
`python3 scripts/test-architecture.py` and `./scripts/check-architecture.sh`.

Applications are also checked by the principle verifiers
([principle verification](../knowledge/principles/13-principle-verification.md)).
Run the ones that apply to the change:

```sh
./scripts/check-style.sh            # Google Java Style: Checkstyle + google-java-format
./scripts/check-semgrep.sh          # hard-coded secrets, sensitive data in logs, injection, crypto, TLS, security config
./scripts/check-policies.sh         # registration, Maven build, Enforcer and NullAway, architecture declaration,
                                    # @NullMarked packages, test class names, no Hibernate schema changes, schemas,
                                    # integration test declaration, Failsafe and integration test code, real tokens
python3 scripts/check-integration-tests.py   # required integration and security rules ran and passed (Failsafe reports)
./scripts/check-api.sh              # OpenAPI and AsyncAPI contracts under services/<name>/api/; breaking changes fail
./scripts/check-sql.sh              # SQLFluff and schema conventions of migrations (DEC-013 K11)
./scripts/check-dependencies.sh     # vulnerabilities and licenses; CRITICAL or HIGH with a fix, forbidden licenses fail (DEC-008)
./scripts/check-duplication.sh      # CPD (report-only)
python3 scripts/check-test-quality.py   # JaCoCo and PIT (report-only unless the service decided thresholds)
```

Each Java application also needs `test-quality.json`
([guide](../config/test-quality/README.md)), with the JaCoCo and PIT plugins pinned
in its build. An application with performance requirements adds k6 scripts with
thresholds under `performance/` ([guide](../config/k6/README.md)).

Review the final diff against the applicable knowledge and dependency rules.
Report what ran, its result, and any remaining limitation. PMD success alone does
not establish architectural compliance; report skipped, unavailable, and failing
checks explicitly.
