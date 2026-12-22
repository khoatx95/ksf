# 15. Integration tests

## What

The integration test catalog lists 181 verification rules in 23 categories (IT-01 to
IT-23) that a Spring Boot service's integration tests must demonstrate. Each rule keeps
the stable ID of the source catalog, such as `IDEM-003`. A service declares its
capabilities; the capabilities select the categories, and the categories' rules become
required for that service. The catalog details the
[integration testing conventions](08-testing-standards.md) (`STD-TEST-02`).

Source: "Spring Boot Integration Tests for Automated Verification", supplied by the user and
adopted with the changes recorded in
[DEC-007](../decisions/DEC-007-integration-tests.md). The catalog is a factory standard,
not an official Spring Boot standard.

## Why

Integration failures between controllers, persistence, messaging, security and external
systems escape unit tests. A list of rules alone does not show that a service verifies
them, and generated code can come with generated tests that drop the hard cases. Rule IDs
tied to executed evidence make the acceptance criteria independent of the code under test:
a required rule without a passing test blocks the change.

## Where

| Part | Location |
|---|---|
| Rules, categories, capabilities and their detection | [integration-tests.json](../../config/standards/integration-tests.json) |
| Service declaration | `services/<name>/integration-tests.json` ([schema](../../config/schemas/integration-tests.schema.json)) |
| Evidence gate: required rules against Failsafe reports | `scripts/check-integration-tests.py` |
| Static rules: declaration, Failsafe, test code | [integration.rego](../../config/conftest/policy/integration.rego) over `scripts/services-inventory.py` |
| CI | `.github/workflows/integration-verification.yml` (pull requests and pushes to `main`, blocking); locally the `pre-commit` hook ([DEC-009](../decisions/DEC-009-local-verification-hooks.md)) |

Tests stay in the canonical test layout of the
[code architecture](../architecture/01-code-architecture.md#source-structure): adapter
integration tests under `adapter/`, startup and wiring tests under `bootstrap/`. The rule
tag carries the category (DEC-007 Q7).

## When

Every Java service under `services/` declares its capabilities. The baseline category
IT-01 (startup) applies to every service. Other categories apply when a capability that
requires them is declared or detected:

| Capability | Meaning | Requires categories |
|---|---|---|
| `rest-api` | The service serves HTTP endpoints | IT-02, IT-11 |
| `relational-database` | The service owns a relational database | IT-03, IT-04, IT-14, IT-16; also ERR-006 |
| `jwt-authentication` | The service authenticates requests with JWT access tokens | IT-05 |
| `rbac` | The service authorizes requests by role or permission | IT-06 |
| `messaging` | The service publishes or consumes messages (catalog: kafka) | IT-07, IT-13; also CONTRACT-005, OBS-005, RESOURCE-005, TENANT-006 |
| `cache` | The service caches data (catalog: redis-cache) | IT-08; also CONS-007, TENANT-005 |
| `external-http-client` | The service calls another service or an external HTTP API | IT-09, IT-12; also RESOURCE-003 |
| `multi-tenant` | The service serves several tenants (declared only) | IT-15; also CACHE-006 |
| `transactional-outbox` | The service publishes events through a transactional outbox | IT-04, IT-07, IT-17 |
| `saga` | The service takes part in a saga | IT-13, IT-17, IT-21 |
| `scheduled-job` | The service runs scheduled jobs | IT-18 |
| `distributed-lock` | The service coordinates instances with a distributed lock | IT-14, IT-22 |
| `rate-limiter` | The service limits request rates | IT-12, IT-14 |
| `observability` | The service exposes metrics, traces or health | IT-20 |
| `api-contract` | The service publishes an OpenAPI or AsyncAPI contract under api/ | IT-10 |
| `connection-pool` | The service uses a JDBC connection pool (HikariCP by default) | IT-23 |
| `configuration-properties` | The service binds @ConfigurationProperties (DEC-007 Q2 addition) | IT-19 |

Capabilities are detected from the build, the code and the declarations (see `detect` in
the registry). A detected capability that is not declared fails the policy check, so a
service cannot drop required categories by leaving a capability out. `multi-tenant` is
declared only. Two names differ from the source catalog: `kafka` is `messaging` and
`redis-cache` is `cache`, because the communication architecture fixes no broker or cache
store. `configuration-properties` is an addition: the source assigns IT-19 to no capability.

## How

### Declaring a service

```json
{
  "buildCommand": ["./mvnw", "--batch-mode", "verify"],
  "failsafeReports": ["target/failsafe-reports"],
  "capabilities": ["rest-api", "relational-database", "connection-pool", "api-contract"],
  "notApplicable": {"API-008": "No endpoint returns a paged collection"},
  "waivers": []
}
```

- `capabilities`: every capability the service has; detection adds a check, not a default.
- `notApplicable`: conditional rules only, each with the reason. Review checks the reason.
- `waivers`: `{"rule": "<RULE-ID>", "decision": "knowledge/decisions/DEC-NNN-....md"}` for an
  unconditional rule. The cited record must be decided and contain an
  `integration-test-decision` block with `{"service": "<name>", "rule": "<RULE-ID>"}`.

### Tagging tests

An integration test class is named `*IT` and runs with Maven Failsafe in the `verify`
phase. A test verifies a rule by carrying JUnit's `@Tag` with the rule ID, on the method
or on the class (then every test of the class counts):

```java
@Tag("IDEM-003")
@Test
void concurrentDuplicateRequestsCreateOneOrder() { ... }
```

`scripts/check-integration-tests.py` runs the declared build, reads the Failsafe XML
reports, and requires each required rule to have at least one tagged test that ran and
passed. A rule fails when no test is tagged, a tagged test did not run, or a tagged test
failed, errored or was skipped. Tags of composed annotations and tags set through
constants are not recognized.

The behavioral rules of the [security gate catalog](16-security-gates.md) (for example
`AUTHN-06`) use the same declaration, tags and gate. That catalog adds the capabilities
`security`, `password-authentication` and `encryption`, and names equivalent rules whose
tagged tests count for both ([DEC-008](../decisions/DEC-008-security-quality-gates.md)).

### Static rules

The policy check (`./scripts/check-policies.sh`, DEC-007 Q2, Q5 and Q6) fails when:

- a Java service has no `integration-tests.json`, or a detected capability is not declared;
- a `notApplicable` entry names an unknown or unconditional rule, or a waiver does not cite
  a decided record with the matching block;
- the root `pom.xml` does not declare `maven-failsafe-plugin` with the `integration-test`
  and `verify` goals (declared, or inherited from `spring-boot-starter-parent`), or sets
  `skipITs`, `skipTests`, `skip`, `maven.test.skip`, `testFailureIgnore` or
  `maven.test.failure.ignore`;
- a rule tag is unknown, or sits on a class that Failsafe does not run (not `*IT`);
- a Testcontainers image in test code has no explicit tag or uses `latest`;
- an `*IT` class calls `Thread.sleep` (use Awaitility with a bound);
- a test tagged with a commit or rollback rule (`TX-001`, `TX-002`, `TX-003`, `TX-008`, `CONS-002`, `CONS-003`) runs in
  a test-managed transaction: `@Transactional`, `@DataJpaTest`, `@DataJdbcTest`,
  `@JdbcTest` or `@JooqTest` without `Propagation.NOT_SUPPORTED` or `NEVER`;
- an `*IT` class replaces a bean of the service's own types with `@MockitoBean`,
  `@MockitoSpyBean`, `@MockBean` or `@SpyBean`. Stub external systems at the boundary
  (WireMock, MockWebServer, Testcontainers); clocks and third-party types may be replaced.

### Rule catalog

"Applies" says whether a rule is required whenever its category is (`always`) or depends on
a specified or configured feature (`conditional`, may be declared not applicable), and which
other capabilities it needs. Partial assurance follows section 10 of the source: a passing
test is evidence for the tested scenarios only.

### IT-01 Application startup

Catalog tools: SpringBootTest. Required by: every service (baseline).

| ID | Rule | Applies |
|---|---|---|
| START-001 | Application context starts successfully | always |
| START-002 | All required beans are initialized | always |
| START-003 | Dependency injection succeeds | always |
| START-004 | Required infrastructure connections are established | conditional |
| START-005 | Invalid required configuration prevents startup | conditional |

### IT-02 REST API

Catalog tools: MockMvc, REST Assured, Testcontainers. Required by: `rest-api`.

| ID | Rule | Applies |
|---|---|---|
| API-001 | Valid request returns expected status and response | always |
| API-002 | Invalid request returns specified validation response (commonly HTTP 400) | always |
| API-003 | Nonexistent resource returns HTTP 404 when specified | conditional |
| API-004 | Duplicate resource returns expected conflict response | conditional |
| API-005 | Unsupported HTTP method returns HTTP 405 where applicable | conditional |
| API-006 | Unsupported media type returns HTTP 415 where applicable | conditional |
| API-007 | Response conforms to API schema | always |
| API-008 | Pagination returns correct results | conditional |
| API-009 | Filtering and sorting work correctly | conditional |
| API-010 | Required request headers are validated | conditional |

### IT-03 Database

Catalog tools: DataJpaTest, Testcontainers, DBUnit. Required by: `relational-database`.

| ID | Rule | Applies |
|---|---|---|
| DB-001 | Records are persisted correctly | always |
| DB-002 | Records are retrieved correctly | always |
| DB-003 | Updates modify intended records | conditional |
| DB-004 | Deletion follows specified semantics | conditional |
| DB-005 | Unique constraints are enforced | conditional |
| DB-006 | Foreign key constraints are enforced | conditional |
| DB-007 | NOT NULL constraints are enforced | conditional |
| DB-008 | Entity relationships are mapped correctly | conditional |
| DB-009 | Custom queries return expected results | conditional |
| DB-010 | Complex data types such as JSONB are mapped correctly | conditional |
| DB-011 | Optimistic locking detects conflicting updates | conditional |
| DB-012 | Auditing fields are populated correctly | conditional |

### IT-04 Transaction

Catalog tools: JUnit, Testcontainers. Required by: `relational-database`, `transactional-outbox`.

| ID | Rule | Applies |
|---|---|---|
| TX-001 | Successful transaction commits all changes | always |
| TX-002 | Failed transaction rolls back required changes | always |
| TX-003 | Partial updates are prevented | always |
| TX-004 | Transaction propagation follows specification | conditional |
| TX-005 | Transaction isolation follows specification | conditional |
| TX-006 | Uncommitted data is not exposed under READ_COMMITTED | conditional |
| TX-007 | Transaction timeout is enforced when configured | conditional |
| TX-008 | Business exceptions trigger specified rollback behavior | always |

### IT-05 Authentication

Catalog tools: Spring Security Test, MockMvc. Required by: `jwt-authentication`.

| ID | Rule | Applies |
|---|---|---|
| AUTHN-001 | Valid credentials authenticate successfully | always |
| AUTHN-002 | Invalid credentials are rejected | always |
| AUTHN-003 | Missing access token is rejected on protected endpoints | always |
| AUTHN-004 | Expired access token is rejected | always |
| AUTHN-005 | Invalid token signature is rejected | always |
| AUTHN-006 | Invalid issuer or audience is rejected when required | conditional |
| AUTHN-007 | Refresh token flow works correctly | conditional |
| AUTHN-008 | Revoked sessions are rejected when revocation is supported | conditional |

### IT-06 Authorization

Catalog tools: Spring Security Test, MockMvc. Required by: `rbac`.

| ID | Rule | Applies |
|---|---|---|
| AUTHZ-001 | Authorized user can access protected resources | always |
| AUTHZ-002 | Insufficient permission returns HTTP 403 where specified | always |
| AUTHZ-003 | Method-level authorization is enforced | conditional |
| AUTHZ-004 | Resource ownership is validated | conditional |
| AUTHZ-005 | Privilege escalation is prevented in tested scenarios | always; partial assurance |
| AUTHZ-006 | Public endpoints remain accessible | conditional |

### IT-07 Messaging

Catalog tools: Testcontainers, Spring Kafka Test, Awaitility. Required by: `messaging`, `transactional-outbox`.

| ID | Rule | Applies |
|---|---|---|
| MSG-001 | Producer publishes to the correct destination | conditional |
| MSG-002 | Message payload conforms to schema | always |
| MSG-003 | Message headers and keys are correct | conditional |
| MSG-004 | Consumer processes valid messages | conditional |
| MSG-005 | Invalid messages follow failure policy | conditional |
| MSG-006 | Failed messages are retried correctly | conditional |
| MSG-007 | Exhausted retries route messages to DLQ when configured | conditional |
| MSG-008 | Acknowledgment follows processing policy | conditional |
| MSG-009 | Duplicate messages do not cause duplicate business effects | conditional |
| MSG-010 | Required message ordering is preserved | conditional; partial assurance |
| MSG-011 | Consumer restart supports expected message recovery | conditional; partial assurance |
| MSG-012 | Serialization and deserialization are compatible | always |

### IT-08 Cache

Catalog tools: Testcontainers, Awaitility. Required by: `cache`.

| ID | Rule | Applies |
|---|---|---|
| CACHE-001 | Cache miss retrieves data from source | always |
| CACHE-002 | Cache hit avoids unnecessary source calls | always |
| CACHE-003 | Cache entries expire according to TTL | conditional |
| CACHE-004 | Data changes trigger required invalidation | always |
| CACHE-005 | Cache refresh follows configured policy | conditional |
| CACHE-006 | Cache keys are isolated between tenants | always with `multi-tenant` |
| CACHE-007 | Cache failure follows specified fallback policy | conditional |
| CACHE-008 | Concurrent cache loading follows stampede protection policy | conditional; partial assurance |

### IT-09 External service

Catalog tools: WireMock, MockWebServer. Required by: `external-http-client`.

| ID | Rule | Applies |
|---|---|---|
| EXT-001 | Correct HTTP method and URL are used | always |
| EXT-002 | Required headers are transmitted | conditional |
| EXT-003 | Authentication credentials are transmitted correctly | conditional |
| EXT-004 | Request body is serialized correctly | conditional |
| EXT-005 | Response body is deserialized correctly | always |
| EXT-006 | External errors are mapped correctly | always |
| EXT-007 | Connection and read timeouts are enforced | always |
| EXT-008 | Malformed responses are handled correctly | always |

### IT-10 Contract

Catalog tools: Spring Cloud Contract, Pact. Required by: `api-contract`.

| ID | Rule | Applies |
|---|---|---|
| CONTRACT-001 | API request conforms to contract | always |
| CONTRACT-002 | API response conforms to contract | always |
| CONTRACT-003 | Required fields are present | always |
| CONTRACT-004 | Field types and formats are correct | always |
| CONTRACT-005 | Message schema conforms to contract | always with `messaging` |
| CONTRACT-006 | Existing consumer expectations remain compatible | always |
| CONTRACT-007 | Error responses conform to contract | always |

### IT-11 Error handling

Catalog tools: MockMvc, REST Assured. Required by: `rest-api`.

| ID | Rule | Applies |
|---|---|---|
| ERR-001 | Business exceptions map to expected error codes | always |
| ERR-002 | Validation errors follow standard response structure | always |
| ERR-003 | Unexpected exceptions return controlled responses | always |
| ERR-004 | Internal stack traces are not exposed | always |
| ERR-005 | Sensitive information is not exposed | always |
| ERR-006 | Database exceptions are translated appropriately | always with `relational-database` |
| ERR-007 | Correlation ID is included when required | conditional |

### IT-12 Resilience

Catalog tools: WireMock, Toxiproxy, Awaitility. Required by: `external-http-client`, `rate-limiter`.

| ID | Rule | Applies |
|---|---|---|
| RES-001 | Transient failures trigger retries | conditional with `external-http-client`; partial assurance |
| RES-002 | Permanent failures are not unnecessarily retried | conditional with `external-http-client`; partial assurance |
| RES-003 | Maximum retry attempts are enforced | conditional with `external-http-client`; partial assurance |
| RES-004 | Retry backoff follows configured policy | conditional with `external-http-client`; partial assurance |
| RES-005 | Circuit breaker opens after configured failures | conditional with `external-http-client`; partial assurance |
| RES-006 | Circuit breaker supports recovery | conditional with `external-http-client`; partial assurance |
| RES-007 | Bulkhead limits concurrent operations | conditional with `external-http-client`; partial assurance |
| RES-008 | Timeout prevents indefinite waiting | always with `external-http-client`; partial assurance |
| RES-009 | Fallback executes when configured | conditional with `external-http-client`; partial assurance |
| RES-010 | Rate limiting rejects excessive requests | always with `rate-limiter`; partial assurance |

### IT-13 Idempotency

Catalog tools: JUnit, Testcontainers. Required by: `messaging`, `saga`.

| ID | Rule | Applies |
|---|---|---|
| IDEM-001 | Repeated requests produce one business effect | conditional |
| IDEM-002 | Duplicate messages do not duplicate records | always with `messaging` |
| IDEM-003 | Concurrent identical requests are handled safely | conditional; partial assurance |
| IDEM-004 | Idempotency keys follow retention policy | conditional |
| IDEM-005 | Same key with different payload follows conflict policy | conditional |
| IDEM-006 | Failed operations can be safely retried | always |

### IT-14 Concurrency

Catalog tools: JUnit, ExecutorService, CountDownLatch. Required by: `relational-database` ([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q7b), `distributed-lock`, `rate-limiter`.

| ID | Rule | Applies |
|---|---|---|
| CON-001 | Concurrent updates do not lose data | always; partial assurance |
| CON-002 | Concurrent inserts preserve uniqueness | conditional; partial assurance |
| CON-003 | Atomic operations preserve business invariants | always; partial assurance |
| CON-004 | Optimistic locking conflicts are handled | conditional; partial assurance |
| CON-005 | Pessimistic locking prevents conflicting operations | conditional; partial assurance |
| CON-006 | Multiple workers cannot claim the same exclusive task | always with `distributed-lock`; partial assurance |
| CON-007 | Concurrent execution preserves business constraints | always; partial assurance |
| CON-008 | Lock contention follows timeout policy | conditional; partial assurance |

### IT-15 Multi-tenancy

Catalog tools: JUnit, MockMvc, Testcontainers. Required by: `multi-tenant`.

| ID | Rule | Applies |
|---|---|---|
| TENANT-001 | Tenant A cannot read Tenant B's data | always |
| TENANT-002 | Tenant A cannot modify Tenant B's data | always |
| TENANT-003 | Tenant A cannot delete Tenant B's data | always |
| TENANT-004 | Database queries respect tenant boundaries | always |
| TENANT-005 | Cache keys include required tenant context | always with `cache` |
| TENANT-006 | Messages propagate required tenant context | always with `messaging` |
| TENANT-007 | Missing tenant context is rejected | always |
| TENANT-008 | Asynchronous execution preserves tenant context | conditional |
| TENANT-009 | Tenant context does not leak between requests | always; partial assurance |

### IT-16 Database migration

Catalog tools: Flyway, Liquibase, Testcontainers. Required by: `relational-database`.

| ID | Rule | Applies |
|---|---|---|
| MIG-001 | Migrations succeed on an empty database | always |
| MIG-002 | Migrations succeed on an existing database | always |
| MIG-003 | Migration checksums are valid | always |
| MIG-004 | Existing data is preserved during migration | always |
| MIG-005 | Required indexes and constraints are created | always |
| MIG-006 | Application works against the migrated schema | always |
| MIG-007 | Previous application version remains compatible when required | conditional |

### IT-17 Data consistency

Catalog tools: Testcontainers, Awaitility. Required by: `transactional-outbox`, `saga`.

| ID | Rule | Applies |
|---|---|---|
| CONS-001 | Related records remain consistent | always; partial assurance |
| CONS-002 | Business data and outbox events commit atomically | always with `transactional-outbox`; partial assurance |
| CONS-003 | Rolled-back operations do not produce committed outbox events | always with `transactional-outbox`; partial assurance |
| CONS-004 | Outbox events are eventually published | always with `transactional-outbox`; partial assurance |
| CONS-005 | Event consumers converge to expected state | conditional; partial assurance |
| CONS-006 | Saga compensation restores specified business invariants | always with `saga`; partial assurance |
| CONS-007 | Cache and database converge after updates | always with `cache`; partial assurance |
| CONS-008 | Recovery does not produce duplicate business effects | always; partial assurance |

### IT-18 Scheduled job

Catalog tools: JUnit, Clock, Awaitility. Required by: `scheduled-job`.

| ID | Rule | Applies |
|---|---|---|
| JOB-001 | Job processes eligible records | always |
| JOB-002 | Job ignores ineligible records | always |
| JOB-003 | Failed execution follows retry policy | conditional |
| JOB-004 | Repeated execution is safe | always |
| JOB-005 | Multiple instances respect distributed scheduling policy | conditional; partial assurance |
| JOB-006 | Execution respects timezone configuration | conditional |
| JOB-007 | Interrupted jobs follow recovery policy | conditional |

### IT-19 Configuration

Catalog tools: ApplicationContextRunner, Spring Boot Test. Required by: `configuration-properties`.

| ID | Rule | Applies |
|---|---|---|
| CFG-001 | Configuration properties bind correctly | always |
| CFG-002 | Required properties are validated | always |
| CFG-003 | Invalid configuration is rejected | always |
| CFG-004 | Environment overrides work correctly | conditional |
| CFG-005 | Profile-specific beans are loaded correctly | conditional |
| CFG-006 | Conditional beans follow configuration | conditional |
| CFG-007 | Disabled features remain inactive | conditional |

### IT-20 Observability

Catalog tools: Micrometer, OpenTelemetry Test SDK. Required by: `observability`.

| ID | Rule | Applies |
|---|---|---|
| OBS-001 | Required request metrics are recorded | always |
| OBS-002 | Error metrics are recorded | always |
| OBS-003 | Business metrics are updated | conditional |
| OBS-004 | Trace context propagates across service calls | conditional |
| OBS-005 | Trace context propagates through messages | always with `messaging` |
| OBS-006 | Structured logs contain required fields | conditional |
| OBS-007 | Logs exclude specified sensitive data | always |
| OBS-008 | Health indicators reflect dependency state | always |

### IT-21 Business workflow

Catalog tools: Spring Boot Test, Testcontainers, REST Assured. Required by: `saga`.

| ID | Rule | Applies |
|---|---|---|
| FLOW-001 | Successful workflow reaches expected final state | always |
| FLOW-002 | Invalid state transitions are rejected | always |
| FLOW-003 | Required business side effects are generated | always |
| FLOW-004 | Failed workflow reaches expected failure state | always |
| FLOW-005 | Compensation executes when required | conditional |
| FLOW-006 | Interrupted workflow can recover | always |
| FLOW-007 | Business invariants survive repeated execution | always |

### IT-22 Distributed coordination

Catalog tools: Testcontainers, Redisson, JUnit. Required by: `distributed-lock`.

| ID | Rule | Applies |
|---|---|---|
| DIST-001 | Distributed lock prevents simultaneous ownership within its specified guarantees | always; partial assurance |
| DIST-002 | Lock is released after successful execution | always; partial assurance |
| DIST-003 | Lock is released after failed execution | always; partial assurance |
| DIST-004 | Expired leases permit recovery | always; partial assurance |
| DIST-005 | Non-owners cannot release another owner's lock | always; partial assurance |
| DIST-006 | Stale workers cannot commit protected changes when fencing is required | conditional; partial assurance |

### IT-23 Resource management

Catalog tools: HikariCP metrics, Micrometer, JUnit. Required by: `connection-pool`.

| ID | Rule | Applies |
|---|---|---|
| RESOURCE-001 | Database connections return to connection pool | always; partial assurance |
| RESOURCE-002 | Connection pool limits are enforced | always; partial assurance |
| RESOURCE-003 | HTTP connections are released or reused | always with `external-http-client`; partial assurance |
| RESOURCE-004 | Worker pool capacity is respected | conditional; partial assurance |
| RESOURCE-005 | Message consumers shut down correctly | always with `messaging`; partial assurance |
| RESOURCE-006 | Application supports graceful shutdown | always; partial assurance |
| RESOURCE-007 | Resources are released after failed operations | always; partial assurance |

## Trade-offs

Executed, tagged evidence makes missing or disabled tests visible and keeps acceptance
criteria out of reach of the code generator. It proves only that a tagged test ran and
passed; whether the assertions match the rule stays a review question. Real containers in
pull-request CI give early failures and cost pipeline time (PC-048). Capability detection
needs maintenance as starters and libraries change.

## Anti-patterns

- Tagging a trivial or assertion-free test with a rule ID to satisfy the gate.
- Declaring an unconditional rule not applicable, or a conditional one without a real reason.
- Mocking the service's own beans in an integration test, or relying on test-managed
  rollback to verify commits.
- Unpinned container images, fixed sleeps instead of bounded waits, and shared mutable
  fixtures that make results order-dependent.
- Treating a partial-assurance rule (concurrency, distributed consistency, resilience,
  resource leaks) as proven for every execution order by one passing run.

## Verification

- `python3 scripts/check-standards-registry.py` checks that this document and
  `config/standards/integration-tests.json` list the same rules, categories, tools and
  capabilities, and that each rule's verifiers exist and run in CI.
- `python3 scripts/test-integration-tests.py` exercises the evidence gate with passing,
  missing, failing, skipped, not-applicable and waived rules, and a real Maven build whose
  Failsafe reports the gate reads.
- `./scripts/check-policies.sh` and `python3 scripts/test-policies.py` cover the static rules.
- Review that each tagged test asserts the rule's outcome, and that every `notApplicable`
  reason holds.
