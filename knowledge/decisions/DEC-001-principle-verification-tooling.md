# DEC-001: Deterministic verification tooling for engineering principles

## What

Decide which deterministic verifiers the repository adopts for the engineering
principles in `knowledge/principles/`, which thresholds they enforce, and how
overlapping verifiers are handled.

- Status: decided
- Conflict / relationship IDs: [STC-001](../standards/13-standard-conflicts.md) (Java style and formatter), [STC-056](../standards/13-standard-conflicts.md) (Checkstyle and SonarQube), [STC-061](../standards/13-standard-conflicts.md#overlapping-verification-tools) (SonarQube and SpotBugs)
- Opened: 2026-12-02
- Decided: 2026-12-02
- Decision maker: repository owner (user), in the session that requested the tooling
- Supersedes / superseded by: the Error Prone and NullAway deferral is superseded by [DEC-004](DEC-004-standards-enforcement.md) Q5

## Why

The user asked to set up deterministic tools for the knowledge principles, using
the supplied mapping "Spring Boot Engineering Principles and Deterministic Tools".
That document is a candidate catalog. It maps about 150 principles to tools across
four levels: L1 static, L2 behavioral, L3 policy and L4 runtime. It recommends a
V1 tool set, and it states that the mappings do not require every tool to be
installed.

Confirmed requirements:

- [Coding standards](../standards/01-coding-standards.md) select Google Java Style
  and list Checkstyle, Spotless, PMD, SpotBugs and SonarQube as common enforcement
  tools.
- The [standards index](../standards/README.md#verification) states that every
  mandatory standard should have a corresponding verification mechanism, and that
  thresholds are set per service profile.
- PMD (single-responsibility structure), ArchUnit (hexagonal dependency rules) and
  SonarQube (centralized Quality Gate) are already adopted and enforced in CI.

Facts relevant to the choice:

- `services/` contains no applications yet. New verifiers can only be proven
  against passing and failing fixtures, as the existing PMD and ArchUnit checks are.
- L2–L4 verifiers (contract tests, policies, load and runtime checks) need running
  services, APIs, deployments or SLOs that do not exist yet.
- Coverage and mutation thresholds are numeric policy, not defaults a tool supplies.

Assumptions: candidate versions are the latest releases as of 2026-12-02: Checkstyle 14.5.0,
google-java-format 2.0.0 (via Spotless 3.12.0), SpotBugs 4.10.5 with FindSecBugs
1.14.0, JaCoCo 0.8.16, PIT 1.30.2, Gitleaks 8.30.1, Semgrep 1.187.0, Trivy 0.77.0,
Spectral 6.17.1, openapi-diff 2.1.7, Conftest 0.71.1, Error Prone 2.53.0 and
NullAway 0.14.4. Compatibility with JDK 21 and with each other has not been
tested yet.

## Where

Repository-wide verification tooling: `config/`, `scripts/`, `tools/`,
`.github/workflows/`, the `Verification` sections of `knowledge/principles/`, and
the verification instructions in `AGENTS.md` and `services/AGENTS.md`. Thresholds
that vary by service profile apply to each application under `services/` once it
exists.

## When

This decision applies to Java applications under `services/` and to repository-wide
scans such as secrets and dependencies. Revisit it when the first application is
added, when a service profile (CRUD, domain, event-driven, financial) is defined,
or when a verifier proves too noisy or too slow for CI.

## How

### Recommendation and question

Work common to every option, which can proceed while this decision is pending:

1. A machine-readable principle verification registry: principle → standard →
   rule → verifier → evidence → quality gate. Each entry has an enforcement level
   (L1–L4) and a status (Direct, Partial or Manual), and records whether it is
   implemented, planned or not yet applicable. A deterministic validator checks
   that every principle in `knowledge/principles/` has an entry, and that every
   entry marked implemented points to a rule that exists in a verifier
   configuration.
2. Additional rules in the already-adopted verifiers, using tool defaults made
   explicit, as the existing PMD ruleset does:
   - ArchUnit:
     - Explicit Dependencies: no field injection.
     - Encapsulation: no public mutable fields.
     - Consistent Error Handling: exception handlers only in inbound web adapters.
   - PMD:
     - KISS: cognitive and cyclomatic complexity.
     - YAGNI: unused private code.
     - Resource Lifecycle: unclosed resources.
     - DRY: CPD duplication.

Options for adopting new tools:

| Option | Adds |
|---|---|
| A. Static V1 (recommended) | Common work, plus: Checkstyle (Google checks) and Spotless (google-java-format) for naming and conventions; SpotBugs with FindSecBugs; Gitleaks; Semgrep custom rules (hard-coded configuration and credentials, unbounded queries, sensitive data in logs); and a JaCoCo and PIT harness that each service configures |
| B. Full section-14 V1 | Option A, plus Trivy, Spectral with OpenAPI Diff, Conftest with JSON Schema policies, and a k6 harness. The API and runtime parts stay unused until services exist |
| C. Minimal | Common work only, with no new tools |

Recommendation: **A**. It covers every L1 principle the catalog marks Direct, and
most of those it marks Partial, with tools the coding standards already name and
nothing that needs a running service. Option B adds tooling that cannot produce
evidence until there are APIs and deployments. Error Prone and NullAway are deferred
in every option until the first application exists, because they change each
application's compiler configuration and need a nullability annotation choice.

Questions:

1. Which option, A, B or C?
2. JaCoCo and PIT thresholds:
   - (a) report only, with each service profile setting its threshold in its own
     configuration (recommended, because the standards make thresholds
     profile-specific); or
   - (b) repository-wide minimums, such as 80% line coverage, 70% branch coverage
     and a 60% mutation score.
3. SpotBugs and SonarQube overlap (STC-061):
   - (a) run SpotBugs as its own gate and import its findings into SonarQube, like
     PMD (recommended); or
   - (b) rely on SonarQube's built-in Java rules and skip SpotBugs.

### User decision

The user answered "1b, 2a, 3b":

1. **Option B**: the full section-14 V1 set. Common work, Checkstyle, Spotless
   (google-java-format), Gitleaks, Semgrep custom rules, a JaCoCo and PIT harness,
   Trivy, Spectral with OpenAPI Diff, Conftest with JSON Schema, and a k6 harness.
2. **(a)**: JaCoCo and PIT are report-only. A service profile may set thresholds in
   its own configuration. No repository-wide minimum is adopted.
3. **(b)**: SpotBugs is not adopted. SonarQube's Java rules cover that ground
   (STC-061). Because SpotBugs is out, FindSecBugs (listed under option A) is out
   too. Static security findings come from Semgrep and SonarQube.

No rationale was given beyond the recommendations above. Error Prone and NullAway
remain deferred until the first application exists, as stated in the
recommendation.
[DEC-004](DEC-004-standards-enforcement.md) Q5 later adopted Error Prone with
NullAway in JSpecify mode for every service, before the first application exists.

Conditions: as with the other answers, any blocking threshold not covered by this
decision (for example the Trivy severity gate) is decided in the relevant
standards or a later record, not invented during implementation.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A | Deterministic L1 evidence for most code-level principles, using tools the coding standards already name | About six new integrations to maintain. Checkstyle, Spotless and SpotBugs overlap partly with SonarQube | Satisfies "every mandatory coding standard has a verifier" for L1. L2–L4 stay manual until services exist |
| B | Tooling is in place before the first API or deployment | More tooling to maintain that cannot produce evidence yet. Trivy results change as its vulnerability database is updated | Same as A. API, policy and runtime checks exist but have nothing to verify |
| C | Smallest change, with no new tools | Naming, formatting, secrets and security findings remain manual | Coding standards that name Checkstyle, Spotless and SpotBugs remain unverified |

## Anti-patterns

- Marking a principle Direct when only one measurable aspect of it is checked.
- Treating passing fixtures as evidence about applications that do not exist yet.
- Adopting a numeric threshold factory-wide without a decision.
- Suppressing findings to make a new tool pass.
- Installing a tool without a rule, threshold and failing fixture that make it a
  real gate.

## Verification

Each adopted verifier needs:

- a pinned version and checksum;
- a runner script;
- a self-test with passing and failing fixtures;
- a CI workflow;
- a registry entry, validated by the registry checker;
- an updated `Verification` section in the relevant principle document.

Implementation: [principle verification](../principles/13-principle-verification.md),
[registry](../../config/principles/registry.json), and the CI workflow
`.github/workflows/principle-verification.yml`.

Evidence from a local run on 2026-12-02 (macOS x86_64, JDK 21). Every self-test
passed:

- `test-principles`
- `test-pmd`, covering the structural and principle rules and report-only CPD
- `test-style`
- `test-semgrep`: 9 expected findings and 9 `ok` cases
- `test-secrets`
- `test-policies`, including the Rego unit tests
- `test-api`
- `test-dependencies`: CVE-2021-44228 reported
- `test-test-quality`
- `test-performance`
- `test-architecture`, together with `PrincipleRulesTest`: 38 ArchUnit tests

`check-principles` validated all 123 principles: 35 enforced, 4 report-only, 11
deferred and 73 not yet applicable. `check-secrets` found no leaks in the branch
history. All other checks reported an explicit skip, because `services/` has no
applications. The fixtures therefore show that the verifiers work; they are not
evidence about any application.

Remaining uncertainty:

- The CI workflow has not run on GitHub yet.
- Run times are several minutes for Semgrep, PMD and Checkstyle fixtures.
- The Trivy gate and the API breaking-change gate are decided in
  [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md).
