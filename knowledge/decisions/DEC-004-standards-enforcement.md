# DEC-004: Deterministic enforcement of engineering standards

## What

Decide which additional deterministic checks enforce the engineering standards in
`knowledge/standards/` 01–12, based on the catalog the user supplied ("Spring Boot
Backend Standards — Deterministic Enforcement Catalog").

- Status: decided
- Conflict / relationship IDs: [STC-029](../standards/13-standard-conflicts.md#database-constraints) (Hibernate schema updates and migration-only schema management), [STC-057](../standards/13-standard-conflicts.md#complementary-relationships) (SemVer and Conventional Commits), [STC-061](../standards/13-standard-conflicts.md#overlapping-verification-tools) (SonarQube and SpotBugs)
- Opened: 2026-12-02
- Decided: 2026-12-02
- Decision maker: repository owner (user), in the session that requested the tooling
- Supersedes / superseded by: supersedes the Error Prone and NullAway deferral in [DEC-001](DEC-001-principle-verification-tooling.md).
  [DEC-009](DEC-009-local-verification-hooks.md) runs the CI workflows for `main` only and adds
  local Git hooks. [DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K22 turns on Error
  Prone's default checks beside NullAway, with every warning an error (Q5 follow-up). [DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K25 adds `*E2E` to the test class
  names of Q2, for end-to-end tests against a deployed service

## Why

The user asked to set up deterministic tools that ensure the standards knowledge
holds. The catalog maps each of the 112 standards in the 12 groups (CODE, ARCH, API,
SEC, DB, MSG, OBS, TEST, REL, CFG, DEP, DOC) to a tool, a rule, a coverage class
(direct, partial, measurement) and a gate (pull request, integration, release,
runtime). Its enforcement policy says:

- never convert a partial check into a claim of complete compliance;
- distinguish passed, failed, not applicable and not verified.

The [standards catalog](../standards/README.md) says listing a standard does not adopt
it, and that every adopted mandatory standard needs a verification mechanism.

Confirmed facts:

- Already enforced by earlier decisions:
  - Google Java Style through Checkstyle and google-java-format (DEC-001);
  - PMD, SonarQube and Semgrep (DEC-001);
  - Gitleaks and Trivy (DEC-001, DEC-002);
  - Spectral, openapi-diff and @asyncapi/diff contract checks (DEC-002, DEC-003);
  - ArchUnit architecture rules and the Maven Enforcer rules (DEC-003).
  - JaCoCo and PIT run report-only (DEC-001).
- `services/` is empty. Integration, release and runtime checks need services,
  databases, brokers or deployments.
- AGENTS.md already requires the eight-section structure for every Markdown file under
  `knowledge/`. Nothing checks it. All 63 knowledge documents comply today.
- All 539 relative links in the repository's 72 Markdown files resolve, including
  their anchors (scan on 2026-12-02).
- Recent commits follow Conventional Commits. Some older ones do not, for example
  `74155db Close SRP verification gaps in PMD and ArchUnit`.
- No knowledge document selects a test naming convention, a schema migration owner, a
  commit convention, a null-safety tool, or exception-handling rules.

Versions checked on 2026-12-02:

- PMD 7.30.0 (already pinned) has the exception-handling rules named in Q6.
- Error Prone 2.53.0, NullAway 0.14.4 and JSpecify 1.0.1 on Maven Central.
- Semgrep 1.187.0 and Conftest 0.71.1 are already pinned.

## Where

- Repository CI: `.github/workflows/`.
- Knowledge and other Markdown files.
- Services under `services/`: Java sources, tests, `src/main/resources` configuration,
  and `pom.xml`.
- Shared configuration in `config/` (PMD, Semgrep, Conftest, Maven).

## When

Decide before the first service is added. Revisit when a check proves too noisy, a
service needs an exception, or a related standard is selected.

## How

### Work that does not depend on this decision

- A standards verification registry, `config/standards/registry.json`. Each row of
  the standards tables in documents 01–12 gets an entry `STD-<GROUP>-NN`, using the
  catalog IDs. Each entry records its coverage, gates, state and checks, or why it is
  not yet verified. A validator fails when a standard has no entry or an entry names a
  check that does not exist. Not-yet-applicable and deferred entries appear in the
  [verification follow-ups](../follow-ups/01-verification-follow-ups.md).
- A knowledge document check: every Markdown file under `knowledge/` has the eight
  sections in order, and every decision record has a valid status. This only enforces
  the existing AGENTS.md rule.

### Not adopted by default

These are left out unless you say otherwise:

| Catalog item | Reason |
|---|---|
| SpotBugs (CODE-05) | PMD, SonarQube and Semgrep already gate static analysis (STC-061 overlap) |
| Spotless plugin, Redocly CLI, oasdiff | google-java-format, Spectral and openapi-diff already cover them |
| markdownlint (DOC-01, DOC-07) | Style rules would rewrite existing documents; Q1 and the structure check cover links and sections |
| commitlint | Q4 uses a small script instead of a Node toolchain |
| Checker Framework (CODE-06) | Alternative to NullAway (Q5) |
| Spring Modulith (ARCH-02) | Modular Monolith is not selected; ArchUnit already checks service and package boundaries |
| Structurizr CLI (ARCH-08, DOC-03) | No C4 model exists; recorded as waiting for a decision |
| CODEOWNERS and protected branches (ARCH-05, DEP-08) | GitHub settings, not repository files; recorded as manual |

Integration, release and runtime checks are recorded as not yet applicable, each
with the trigger that makes it applicable. Examples are MockMvc, Testcontainers,
Spring Security Test, pgTAP, broker tests, OpenTelemetry, promtool, k6, Syft and
Cosign.

### Recommendation and question

Six questions. Answer each one separately.

**Q1. Should CI fail when a relative link or anchor in a Markdown file does not
resolve?**

- **Yes (recommended):** a Python check (no new tool) resolves every relative link and
  `#anchor` in the repository's Markdown files. External URLs are not fetched. All
  links resolve today.
- **No:** links are checked by review only.

**Q2. Should test classes be named `*Test` (unit tests, run by Surefire) or `*IT`
(integration tests, run by Failsafe)?**

- **Yes (recommended):** a Semgrep rule fails a class under `src/test/java` that
  declares JUnit test methods and whose name ends in neither `Test` nor `IT`. `@Nested`
  inner classes are exempt. Without this, a class named for example `OrderTests` or
  `OrderSpec` compiles but may never run in the expected phase.
- **No:** no test naming convention is selected.

**Q3. Should service configuration be forbidden from letting Hibernate change the
schema (STC-029)?**

- **Yes (recommended):** a Conftest policy reads every `application*.yml`, `.yaml`
  and `.properties` file under `services/*/src/main/resources`. It fails when
  `spring.jpa.hibernate.ddl-auto` or `hibernate.hbm2ddl.auto` is set to anything
  other than `validate` or `none`. Schema changes then come only from migrations. The
  choice between Flyway and Liquibase (STC-002) stays open until a service owns a
  database.
- **No:** STC-029 stays open until a service owns a database.

**Q4. Should new commits follow Conventional Commits 1.0.0 (STC-057)?**

- **Yes (recommended):** a CI job checks the subject line of each new commit in a
  push or pull request: `type(scope)!: description`, with types `feat`, `fix`, `docs`,
  `refactor`, `test`, `build`, `ci`, `chore`, `perf`, `style` and `revert`. Merge
  commits and commits already on `main` are skipped. Commit types do not decide
  release versions; SemVer releases need their own decision.
- **No:** commit messages stay unchecked.

**Q5. Should every service compile with Error Prone and NullAway, using JSpecify
annotations, so that possible null dereferences fail the build (CODE-06)?**

- **Yes (recommended):** Spring Framework 7 and Spring Boot 4 annotate their APIs
  with JSpecify, so NullAway catches null misuse across framework calls.
  - Each service's `pom.xml` configures the compiler with Error Prone 2.53.0 and
    NullAway 0.14.4, in JSpecify mode at error level.
  - Every production package has a `package-info.java` annotated `@NullMarked`.
  - Conftest checks the compiler configuration, like the Enforcer configuration.
  - Semgrep or ArchUnit checks the package annotations.
- **No:** null safety stays a review concern.

**Q6. Should PMD fail on these exception-handling patterns in production code
(CODE-07)?**

The rules are `EmptyCatchBlock`, `AvoidCatchingThrowable`, `AvoidCatchingNPE`,
`AvoidLosingExceptionInformation`, `PreserveStackTrace`, `AvoidPrintStackTrace`,
`DoNotThrowExceptionInFinally`, `ReturnFromFinallyBlock`,
`AvoidThrowingRawExceptionTypes` and `AvoidThrowingNullPointerException`.

- **Yes (recommended):** the rules join the PMD principles ruleset, and every finding
  fails. `AvoidCatchingGenericException` is left out, because top-level handlers such
  as message listeners legitimately catch `Exception`. Exceptions use the existing
  scoped PMD exception file.
- **No:** exception handling stays a review concern. MockMvc tests of the
  exception-to-response mapping wait for an HTTP service either way.

### User decision

The user answered Yes to Q1–Q6, each time the recommended answer. No further rationale
was given.

**Q1, links.** `python3 scripts/check-docs.py` resolves every relative link and
`#anchor` in the repository's Markdown files, outside fenced code blocks. Anchors are
GitHub heading slugs or explicit `<a id>` targets. External URLs are not fetched. The
same script checks the eight-section structure of knowledge documents and the status
of decision records.

**Q2, test naming.** A test source file under `src/test/java` that declares JUnit
test methods (`@Test`, `@ParameterizedTest`, `@RepeatedTest`, `@TestFactory` or
`@TestTemplate`) and is not abstract must be named `*Test` or `*IT`. `@Nested` classes
run through their enclosing class, so only the file's top-level class counts.
Implementation note: this is a Conftest policy over the services inventory, not a
Semgrep rule as the question proposed. The Semgrep scan excludes `src/test/` on
purpose, because test sources contain fake credentials.

**Q3, schema changes.** A Conftest policy (`config/conftest/policy/config.rego`) reads
every `application*.yml`, `.yaml` and `.properties` file under a service's
`src/main/resources`, each YAML document separately. These settings fail with any value
other than those listed:

| Setting | Allowed values |
|---|---|
| `spring.jpa.hibernate.ddl-auto` | `validate`, `none` |
| `hibernate.hbm2ddl.auto`, including under `spring.jpa.properties` | `validate`, `none` |
| `jakarta.persistence.schema-generation.database.action` | `none` |

Keys match in dotted or nested form and with relaxed binding (`ddl_auto`, `ddlAuto`).
The JPA setting is included because it is the same automatic schema change under its
standard name. A placeholder such as `${DDL_AUTO:update}` fails, because its value is
not known statically. STC-029 is settled for every service: only migrations change a
schema. STC-002, Flyway or Liquibase, stays open until a service owns a database.

Limit: Spring Boot defaults `ddl-auto` to `create-drop` for an embedded database when
no migration tool is present. A service that sets nothing is not caught. Choosing a
migration tool (STC-002) closes that gap.

**Q4, commits.** `python3 scripts/check-commits.py <range>` checks the subject line of
each non-merge commit in the range against Conventional Commits 1.0.0:
`type(scope)!: description`. The types are `feat`, `fix`, `docs`, `refactor`, `test`,
`build`, `ci`, `chore`, `perf`, `style` and `revert`.

- In CI, the range is the pull request's commits, or the pushed commits that are not
  on `main`.
- Existing history is not rewritten. `config/commits/conventional-commits.json`
  records the last commit before the decision, `1e9f9cd`, as the baseline. Commits
  reachable from it are skipped. Without a baseline, a pull request from `dev` to
  `main` would fail on ten older commits.
- Commit types do not decide release versions. SemVer releases (STC-057) need their own
  decision.

**Q5, null safety.** Every Java service compiles with Error Prone 2.53.0 and NullAway
0.14.4 in JSpecify mode. A fixture build on 2026-12-02 (JDK 21.0.8, Maven 3.9.11,
maven-compiler-plugin 3.14.1) established the required configuration:

- `annotationProcessorPaths`: `com.google.errorprone:error_prone_core:2.53.0` and
  `com.uber.nullaway:nullaway:0.14.4`.
- `compilerArgs`:
  - `-XDcompilePolicy=simple`;
  - `--should-stop=ifError=FLOW`;
  - `-XDaddTypeAnnotationsToSymbol=true`. Error Prone refuses to start without it on
    JDK 21.
  - `-Xplugin:ErrorProne -XepDisableAllChecks -Xep:NullAway:ERROR -XepOpt:NullAway:OnlyNullMarked=true -XepOpt:NullAway:JSpecifyMode=true`.
- `.mvn/jvm.config` exports the `jdk.compiler` packages to Error Prone. Without it the
  compiler fails with `IllegalAccessError`.
- An `org.jspecify:jspecify` dependency, and a `package-info.java` annotated
  `@NullMarked` in every production package.

`-XepDisableAllChecks` limits Error Prone to NullAway. Its other checks were not
decided. Conftest checks the processor versions, the NullAway arguments, the absence
of `-XepExcludedPaths` and of a weaker NullAway level (`WARN`, `OFF`),
`.mvn/jvm.config`, and the package annotations. The templates are
`config/maven/nullaway-compiler-plugin.xml` and `config/maven/jvm.config`. The compiler
itself rejects possible null dereferences, in every service build, including the one
`check-architecture.sh` runs.

**Q6, exception handling.** `config/pmd/standards.xml` adds the ten listed rules, with
PMD 7.30.0 defaults, to the production-code PMD run (`check-structure.sh`). Findings
fail like the other PMD rules. Scoped exceptions use `config/pmd/exceptions.json`.

## Trade-offs

| Answer | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Yes | Moved or renamed documents cannot leave dangling references | A rename must update every link in the same change | Documentation links enforced |
| Q1 No | Nothing to maintain | Broken links surface only when someone follows them | Unchanged |
| Q2 Yes | Every test class runs in the intended Maven phase | Existing naming styles such as `*Tests` are rejected | TEST-09 enforced |
| Q2 No | Free naming | Misnamed tests can silently not run | TEST-09 open |
| Q3 Yes | Schema changes are reviewable migrations; settles STC-029 before any database exists | Prototypes cannot rely on schema auto-creation | DB-03 partially enforced |
| Q3 No | No constraint yet | A service could ship `ddl-auto=update` | STC-029 open |
| Q4 Yes | Readable history; release tooling can use commit types later | Every contributor and agent must follow the format; a bad message needs an amend or rebase | DEP-02 enforced for new commits |
| Q4 No | No friction | Inconsistent history | DEP-02 open |
| Q5 Yes | Null dereferences found at compile time, consistent with Spring's own annotations | Error Prone adds compiler configuration and build time; every package needs `@NullMarked`; some third-party code needs annotations | CODE-06 enforced for annotated code |
| Q5 No | Simpler builds | Null errors found only by tests or in production | CODE-06 open |
| Q6 Yes | Swallowed and lost exceptions fail early | Occasional legitimate patterns need a scoped exception | CODE-07 partially enforced |
| Q6 No | Fewer findings | Exception misuse found only in review | CODE-07 open |

## Anti-patterns

- Adopting every catalog tool, or overlapping tools for the same rule.
- Marking a standard enforced when a check covers only part of it, without recording
  what remains.
- Treating passing fixtures as evidence about services that do not exist yet.
- Adding a check without failing fixtures.

## Verification

Each adopted check needs passing and failing fixtures, a self-test and a CI job. The
standards registry maps each standard to its check, or to why it is not yet verified.

Evidence recorded on 2026-12-02, run locally with JDK 21.0.8 and Maven 3.9.11. The
`standards-verification.yml` workflow had not yet run on GitHub.

| Question | Self-test | Shows |
|---|---|---|
| Q1 | `python3 scripts/test-docs.py` | Broken file, anchor, reference and outside links fail; code spans and external URLs are ignored; missing knowledge sections and decision status mismatches fail |
| Q2, Q3, Q5 | `python3 scripts/test-policies.py` (with 41 Conftest unit tests) | Missing or weakened NullAway configuration, unmarked packages, misnamed test classes and Hibernate schema changes fail; test resources are out of scope |
| Q4 | `python3 scripts/test-commits.py` | Nonconforming subjects fail; merge commits and history before the baseline are skipped; push ranges for new and force-pushed branches |
| Q5 | `python3 scripts/test-null-safety.py` | Real Maven builds: a `@Nullable` dereference in a `@NullMarked` package fails compilation, checked code passes, unmarked packages are ignored, and a build without `.mvn/jvm.config` fails |
| Q6 | `python3 scripts/test-pmd.py` | All ten exception-handling rules fire on a violating fixture, and none on handled code |

`python3 scripts/check-standards-registry.py`, `scripts/test-standards-registry.py`,
`scripts/check-docs.py`, `scripts/check-principles.py`,
`scripts/check-architecture-registry.py` and `scripts/follow-ups.py --check` passed, as
did the existing PMD, ArchUnit, Maven Enforcer, SonarQube preparation and API
self-tests. The service-level checks (`check-policies.sh`, `check-structure.sh`,
`check-style.sh`, `check-semgrep.sh`, `check-architecture.sh`, `check-api.sh`) pass or
skip because `services/` has no application yet, so they say nothing about services.
SonarQube server verification was unavailable.
