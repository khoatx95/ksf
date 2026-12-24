# DEC-007: Integration test verification for Spring Boot services

## What

Decide how the integration test catalog the user supplied ("Spring Boot Integration
Tests for Automated Verification") becomes a deterministic gate for services under
`services/`. The decision covers which rules a service must verify, what counts as
evidence, when the tests run, and the static rules for integration test code.

- Status: decided
- Conflict / relationship IDs: PC-048, PC-050, PC-051, STC-055; the test layout
  conflicts with the canonical [code architecture](../architecture/01-code-architecture.md)
- Opened: 2026-12-03
- Decided: 2026-12-03
- Decision maker: repository owner (user), in the session that requested the tooling
- Supersedes / superseded by: none; builds on [DEC-001](DEC-001-principle-verification-tooling.md).
  [DEC-009](DEC-009-local-verification-hooks.md) narrows the Q4 CI stage to pull requests and
  pushes to `main`; the `pre-commit` hook runs the tests for other branches (amended 2026-12-24: CI runs on every pushed branch and the hook is gone)
  (report-only coverage) and [DEC-004](DEC-004-standards-enforcement.md) Q2 (`*IT` classes
  run by Failsafe)

## Why

The catalog lists 181 verification rules in 23 categories (IT-01 to IT-23), with stable
IDs such as `IDEM-003`. It selects categories by service capability (for example
`rest-api` needs startup, REST API and error handling). It says that a required test
that fails, is missing or cannot execute blocks acceptance, and that repair agents must
not weaken acceptance criteria. It calls itself a proposed factory standard.

Confirmed facts:

- `STD-TEST-02` (integration testing conventions) and `STD-TEST-10` (test data
  management) are registered as not yet applicable, waiting for the first service.
- DEC-004 Q2 already requires test classes to be named `*Test` (Surefire) or `*IT`
  (Failsafe). Nothing checks that Failsafe runs, or which behavior the `*IT` classes
  verify.
- Spring Boot 4.2.0's `spring-boot-starter-parent` configures `maven-failsafe-plugin`
  3.6.1 in `pluginManagement` with the `integration-test` and `verify` goals, and manages
  Testcontainers 2.0.5. A service that declares the plugin gets both goals.
- The catalog's behavioral rules can only be checked by tests inside each service. A
  repository check can verify that each required rule has a test that ran and passed;
  whether that test asserts the right outcome stays a review question.
- The catalog's directory structure (`integration/<category>/`) differs from the
  canonical test layout, which mirrors production roles (`adapter/` for adapter
  integration and contract tests, `bootstrap/` for wiring and startup tests).
- `services/` is empty, so no rule can run against a real service yet.

## Where

- The catalog and its mapping: `knowledge/standards/15-integration-tests.md` and
  `config/standards/integration-tests.json`, validated by
  `scripts/check-standards-registry.py`.
- Per-service declaration: `services/<name>/integration-tests.json`.
- Evidence gate: `scripts/check-integration-tests.py` (Failsafe reports and test sources).
- Build and declaration policies: `config/conftest/policy/integration.rego`.
- Test code rules: `integration.rego`, from test source facts in the inventory.

## When

Decide before the first service is added. Revisit when a rule proves impractical for a
real service, when a capability appears that the vocabulary does not name, or when the
pipeline time of the integration suites becomes a delivery problem (PC-048, PC-051).

## How

### Work that does not depend on this decision

- The catalog becomes knowledge document `15-integration-tests.md`, with rule IDs
  unchanged. A registry maps each rule to its category, the capabilities that require
  it, its assurance level from the catalog (deterministic or partial), and its state.
- `STD-TEST-02` keeps citing the testing standards row and points to the new catalog.

### Not adopted by default

| Catalog item | Reason |
|---|---|
| Specification YAML, test generator and repair agent loop (catalog section 6) | The catalog calls its YAML illustrative and unvalidated; the factory has no generator yet. Rule IDs and the evidence gate keep the acceptance criteria independent of generated code |
| Verification registry directories (catalog section 11) | The repository already keeps registries under `config/`; the new one sits beside the other standards registries |
| Mandatory tool choices (REST Assured, WireMock, Pact, Toxiproxy, DBUnit) | The catalog lists them as options. The gate checks rule evidence, not which library produced it |
| End-to-end, contract and non-functional stages (catalog section 8) | Covered by `STD-TEST-03`, `STD-TEST-04` and `STD-TEST-06`, which stay not yet applicable |

### Recommendation and questions

Seven questions. Answer each one separately.

**Q1. Should the catalog become the integration test standard, with every rule in a registry?**

- **Yes (recommended):** `15-integration-tests.md` holds the 181 rules. The registry
  `config/standards/integration-tests.json` maps each to its category, requiring
  capabilities, assurance and state. Each rule is enforced through the evidence gate
  (Q3) once a service declares a capability that requires it. The standards validator
  checks that the registry and the document agree.
- No: keep `STD-TEST-02` as one not-yet-applicable row and decide rules when the first
  service exists.

**Q2. Should each service declare its capabilities, checked against what its code shows?**

- **Yes (recommended):** `services/<name>/integration-tests.json` lists `capabilities`
  from the catalog's vocabulary. Conftest fails when the build or code shows a capability
  that is not declared:

  | Capability | Detected from |
  |---|---|
  | `rest-api` | `request-response` communication or an `adapter.in.web` package |
  | `relational-database` | JPA, JDBC, jOOQ, Flyway or Liquibase starters and drivers |
  | `jwt-authentication` | `spring-boot-starter-oauth2-resource-server` |
  | `rbac` | `@PreAuthorize`, `@PostAuthorize`, `@Secured` or `@RolesAllowed` in production code |
  | `messaging` | `event-driven` communication, Kafka, AMQP, Pulsar or Spring Cloud Stream |
  | `cache` | `spring-boot-starter-cache`, `@EnableCaching` or `@Cacheable`-family annotations |
  | `external-http-client` | an `adapter.out.client` package |
  | `transactional-outbox` | the declared pattern `distributed-transaction/transactional-outbox` |
  | `saga` | a declared saga pattern (choreography or orchestration) |
  | `scheduled-job` | `@Scheduled`, `@EnableScheduling`, or Quartz |
  | `distributed-lock` | Redisson, ShedLock or Spring Integration lock registries |
  | `rate-limiter` | Resilience4j rate limiter or Bucket4j |
  | `observability` | Actuator or Micrometer tracing |
  | `api-contract` | an OpenAPI or AsyncAPI contract under `api/` |
  | `connection-pool` | JDBC (HikariCP is Spring Boot's default pool) |
  | `multi-tenant` | declared only; nothing detects it |

  Two departures from the catalog: `kafka` becomes `messaging` and `redis-cache`
  becomes `cache`, because the communication architecture does not fix a broker or cache
  store. Two additions: every service verifies startup (IT-01), and a service that binds
  `@ConfigurationProperties` verifies configuration (IT-19), which the catalog's
  capability table leaves unassigned.
- No: required categories are chosen per service in review.

**Q3. Should each required rule need a tagged integration test that ran and passed?**

- **Yes (recommended):** a test verifies a rule by carrying JUnit `@Tag("<RULE-ID>")` on
  its method or class, in an `*IT` class. `scripts/check-integration-tests.py` runs the
  service build and reads the Failsafe XML reports. Each required rule needs at least one
  tagged test that ran and passed. Missing, skipped, failing and erroring tests all block.
  Rules the registry marks conditional (their text depends on a configured or specified
  feature, such as pagination, DLQ, refresh tokens or circuit breakers) may be listed in
  `notApplicable` with a reason. An unconditional rule can only be waived by a decided
  record containing an `integration-test-decision` block for that service and rule, so an
  agent cannot weaken the criteria on its own.
- No: rule coverage is reviewed by hand; Failsafe alone decides pass or fail.

**Q4. Should integration tests run with Testcontainers in pull-request CI and block the merge? (PC-048, PC-051)**

- **Yes (recommended):** a new workflow "Integration verification" runs the evidence gate
  for every service on each pull request. GitHub-hosted Ubuntu runners provide Docker.
  Pull requests take longer, and a slow suite delays every merge. Services are small now,
  and later failures would reach `main`.
- No: run them after merge or nightly; pull requests get faster feedback, and a failure
  is found after the change is in `main`.

**Q5. Should the build and test code rules below be enforced?**

- **Yes (recommended):**
  - Conftest: the root `pom.xml` declares `maven-failsafe-plugin` with the
    `integration-test` and `verify` goals (declared or inherited from
    `spring-boot-starter-parent`). It must not set `skipITs`, `skipTests`,
    `testFailureIgnore` or `maven.test.failure.ignore`.
  - Semgrep: Testcontainers images name an explicit version, never `latest` or no tag
    (pinned container versions, catalog section 10).
  - Semgrep: `*IT` classes do not call `Thread.sleep`; asynchronous assertions use
    Awaitility with a bound (catalog section 10).
  - Evidence gate: tests tagged with a commit or rollback rule (`TX-001` to `TX-003`,
    `TX-008`, `CONS-002`, `CONS-003`) must not run in a test-managed transaction
    (`@Transactional`, `@DataJpaTest`, `@DataJdbcTest`, `@JdbcTest`, `@JooqTest`) unless
    it is disabled with `Propagation.NOT_SUPPORTED` or `NEVER` (catalog section 4: test
    rollback masks production behavior).
- No: only the evidence gate (Q3).

**Q6. Should integration tests use the service's real components instead of mocked beans? (PC-050)**

- **Yes (recommended):** `*IT` classes must not replace beans whose type belongs to the
  service's own base package with `@MockitoBean`, `@MockitoSpyBean`, `@MockBean` or
  `@SpyBean`. External systems are stubbed at the boundary (WireMock, MockWebServer,
  Testcontainers), as the catalog's testing strategy requires (catalog section 4). Clocks
  and third-party types may still be replaced.
- No: mocked internal beans are allowed in integration tests.

**Q7. Should integration tests keep the canonical test layout instead of the catalog's `integration/<category>/` directories?**

- **Yes (recommended):** tests stay in the canonical layout (`adapter/`, `application/`,
  `bootstrap/`), which mirrors production roles. The rule tag (Q3) already carries the
  category, so the directory adds no information, and the documented architecture does
  not change.
- No: adopt the catalog's `integration/<category>/` tree and change the canonical layout
  in `01-code-architecture.md`.

### User decision

On 2026-12-03 the user answered **Yes** to Q1 to Q7, the recommended option each time.
Scope: every Java service under `services/`. The departures from the catalog listed in
Q2 (`messaging`, `cache`, startup for every service, configuration for
`@ConfigurationProperties`) and the layout of Q7 are part of the decision.

| Question | Decision | Implemented by |
|---|---|---|
| Q1 catalog | The 181 rules form the integration test standard | `knowledge/standards/15-integration-tests.md`, `config/standards/integration-tests.json`, `scripts/check-standards-registry.py` |
| Q2 capabilities | Declared in `integration-tests.json`; detected capabilities must be declared | `scripts/integration_tests.py` (detection), `config/conftest/policy/integration.rego` |
| Q3 evidence | Each required rule needs a tagged `*IT` test that ran and passed | `scripts/check-integration-tests.py` |
| Q4 stage | Pull-request CI, blocking | `.github/workflows/integration-verification.yml` |
| Q5 hygiene | Failsafe goals and no skipping; pinned images; no `Thread.sleep`; no test-managed transaction for commit and rollback rules | `integration.rego` (see the implementation note) |
| Q6 real beans | No mocked beans of the service's own types in `*IT` classes | `integration.rego` |
| Q7 layout | Canonical test layout kept | No placement rule; rule tags carry the category |

A waiver of an unconditional rule cites a decided record containing a fenced block with
the info string `integration-test-decision` and the JSON object
`{"service": "<name>", "rule": "<RULE-ID>"}`. The record and its scope are reviewed like
any other decision. This record contains no such block, so it approves no waiver.

Implementation note: Q5 proposed Semgrep for pinned images and `Thread.sleep`. Semgrep's
default ignore list skips `test/` directories, so `./scripts/check-semgrep.sh` never scans
`src/test/java`. Both rules are therefore checked by `integration.rego` from facts the
inventory extracts from test sources, like the other test code rules. The decided rules are
unchanged. Because the checks apply to test code, `STD-TEST-10` (test data management) and
the principle `testing/deterministic-testing` become enforced in part, for pinned images and
bounded waits; fixture isolation, seeds and fixed clocks stay review items.

Conflict outcomes for this scope:

- PC-048 (production-like testing and fast feedback): real dependencies through
  Testcontainers, in pull-request CI.
- PC-050 (test isolation and end-to-end validation): integration tests use the real
  internal components; end-to-end tests stay `STD-TEST-04`.
- PC-051 (quality gates and deployment frequency): missing, skipped and failing required
  rule tests block the merge.
- STC-055 (unit and integration testing complement each other): Surefire runs `*Test`,
  Failsafe runs `*IT`, and neither replaces the other.

### Options compared

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| All recommended | Every required rule has executed evidence; agents cannot drop criteria silently; one layout | Slower pull requests; teams tag tests with rule IDs; capability detection needs maintenance as starters change | Satisfies the catalog's blocking rule; assertion quality stays manual |
| Review only | No new tooling | Missing or skipped rule tests go unnoticed | Does not satisfy "missing tests block acceptance" |

## Trade-offs

A rule-tag gate turns the catalog into checkable evidence, but it proves only that a
tagged test ran and passed, not that it asserts the right thing. Capability detection
prevents a service from hiding a capability, at the cost of a detection table to keep
current. Running Testcontainers on every pull request gives early failures and costs
pipeline time.

## Anti-patterns

- Tagging a trivial test with a rule ID to satisfy the gate.
- Marking an unconditional rule not applicable instead of recording a decision.
- Treating the catalog's partial-assurance rules (concurrency, distributed consistency,
  resilience, resource leaks) as proven by one passing run.
- Disabling or skipping a required test to make a build green.

## Verification

Each adopted rule needs passing and failing fixtures, a self-test and a CI job. The
integration test registry maps each catalog rule to its check.

Evidence recorded on 2026-12-03, run locally (not yet on GitHub CI):

- Evidence gate: `python3 scripts/test-integration-tests.py` passes. It covers:
  - fixture cases: passing rules with method, class, nested-class and parameterized tags;
    missing tags; tests that did not run; failed, erroring and skipped tests;
  - invalid declarations: an unconditional rule declared not applicable, and an unknown
    capability;
  - a capability the code shows but the declaration omits;
  - missing reports and a failing build command;
  - waivers: only a decided record with the matching block approves one;
  - a real Spring Boot 4.2.0 build using the parent's Failsafe 3.6.1 configuration. It
    passes; a `@Disabled` tagged test fails the gate as skipped; a failing tagged test fails
    the build.
- `python3 scripts/check-integration-tests.py` skips because `services/` has no service.
- Static rules: `conftest verify` passes 68 tests, 15 of them in `integration_test.rego`.
  `python3 scripts/test-policies.py` passes end to end through the inventory, Conftest
  and the schemas.
- Catalog: `python3 scripts/check-standards-registry.py` reports 181 integration test rules
  in 23 categories, all enforced, 101 always required when their category applies.
  `python3 scripts/test-standards-registry.py` detects each kind of catalog drift.
- The principle, architecture, pattern and documentation self-tests pass, as do
  `./scripts/check-policies.sh` and `python3 scripts/follow-ups.py --check`.
