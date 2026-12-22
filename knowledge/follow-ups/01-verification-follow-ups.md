# 1. Verification follow-ups

## What

This record lists the principle, architecture, architecture test, standards, security gate and
pattern verifications that cannot apply yet, and what must happen before each one can. It covers:

- every entry of the [principle registry](../../config/principles/registry.json), the
  [architecture registry](../../config/architecture/registry.json), the
  [architecture test registry](../../config/architecture/tests.json), the
  [standards registry](../../config/standards/registry.json), the
  [security gate registry](../../config/standards/security-gates.json) and the
  [pattern registry](../../config/patterns/registry.json) in state `deferred` or
  `not-yet-applicable`, grouped by its trigger;
- the checks that run without a gate (`report-only`);
- the open follow-up decisions recorded in DEC-001 to DEC-008.

The tables under [How](#how) are generated from the registries by
`python3 scripts/follow-ups.py`; the rest of this document is written by hand.

## Why

[Principle verification](../principles/13-principle-verification.md),
[architecture verification](../architecture/05-architecture-verification.md),
[architecture tests](../architecture/06-architecture-tests.md),
[standards verification](../standards/14-standards-verification.md),
[security gates](../standards/16-security-gates.md) and
[pattern verification](../patterns/13-pattern-verification.md) adopted every
check that can produce evidence today. Most remaining checks need something that
does not exist yet: a service, a database, an event broker, a deployment, a load
environment, or a decision. Without a single list, those checks are easy to forget
when their trigger arrives, and the registries would silently keep saying "not yet".

## Where

| Artifact | Purpose |
|---|---|
| [config/follow-ups/triggers.json](../../config/follow-ups/triggers.json) | The triggers, in the order used below |
| `trigger` field in the six registries | The trigger of each deferred or not-yet-applicable entry; required by the registry validators |
| `scripts/follow-ups.py` | Generates the tables below; `--check` fails in CI when they are out of date |

## When

Read this record when one of these happens:

- the first service is added;
- a service declares a pattern in `architecture.json`;
- a service gains a database, events, remote calls, security or a cache;
- deployments, release artifacts or a load environment are introduced;
- a security vulnerability is fixed;
- SLOs are defined;
- a decision about a listed tool is due.

For each item under the trigger that just happened, adopt the check through the
[decision workflow](../decisions/README.md) where needed, move the registry entry to its
new state, and regenerate this record.

The first service of the repository this one was split from fired the triggers
`first-service`, `http-api`, `database` and `security` on 2026-12-03. Their entries were
re-triaged in three ways:

- Entries that the adopted integration and security rule catalog already verifies became
  `enforced`, with the evidence gate as their verifier. Examples are atomicity, schema
  evolution, input validation, RBAC and token-based authentication.
- Entries that need a tool, threshold or convention now wait for `decision`. Examples are
  observability, ASVS level, approved BOM, SQLFluff and retention.
  [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 decided 36 of them the same day.
  Most are now enforced, two are manual review, and the rest wait for `deployment`,
  `feature-flags` or `identity-federation`, or, for property-based testing, for a jqwik
  release that supports JUnit 6.
- Entries that the first service did not use moved to the trigger that will really bring
  them: `pattern-adoption`, `deployment`, `remote-calls`, `service-interaction`, `events`
  or `release`.

This repository started with no service
([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K47). Entries whose only
verifiers were that service's own tests became `not-yet-applicable` again, under the trigger
of the service that will bring those tests back.

## How

### Open follow-up decisions

| Item | Recorded in | Current state | Follow-up |
|---|---|---|---|
| Payload schema compatibility of AsyncAPI event contracts | [DEC-003](../decisions/DEC-003-architecture-fitness-functions.md), [DEC-011](../decisions/DEC-011-event-payload-checks.md) | Decided (DEC-011 Q2): payload changes that break the other side of a channel fail, classified by direction (`tools/asyncapi-diff/payload.cjs`); a changed `pattern` or another keyword fails as not provably compatible | Extend the rules when a contract uses a keyword they do not cover |
| Vulnerabilities without a fix, and MEDIUM or lower ones | [DEC-002](../decisions/DEC-002-vulnerability-and-api-compatibility-gates.md), [DEC-008](../decisions/DEC-008-security-quality-gates.md), [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K33 | Decided (DEC-013 K33 Q3): CRITICAL fails even without a fix, unless an exception expiring within 90 days accepts it; HIGH without a fix, MEDIUM and lower are reported | Revisit when the gate proves too lenient |
| Restricted and reciprocal licenses | [DEC-008](../decisions/DEC-008-security-quality-gates.md), [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K33 | Decided (DEC-013 K33 Q4): a package with only forbidden or strong copyleft (GPL without the Classpath exception) licenses fails; LGPL, Classpath-exception GPL, EPL and MPL are reported | Revisit if services are ever distributed to others |
| Coverage and mutation thresholds | [DEC-001](../decisions/DEC-001-principle-verification-tooling.md) | Decided per service; no service exists yet | A new service sets its thresholds in its `test-quality.json` with a decided record |
| Error Prone checks other than NullAway | [DEC-004](../decisions/DEC-004-standards-enforcement.md), [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K22 | Decided (DEC-013 K22): Error Prone's default checks run in every service build, and `-Werror` makes every finding fail it | None; enabling further checks beyond the defaults needs a decision |
| Schema migration tool | [DEC-004](../decisions/DEC-004-standards-enforcement.md), [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 | Decided (DEC-013 K23 Q1): every service with a relational database migrates with Flyway; Liquibase is rejected (`dependencies.rego`) | None |
| Release versioning | [DEC-004](../decisions/DEC-004-standards-enforcement.md), [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 | Decided (DEC-013 K23 Q3): per-service SemVer from Conventional Commits, tagged `<service>-v<version>` (`config/commits/README.md`) | Implement with the first release pipeline (STD-DEP-01) |
| Owner approval | [DEC-004](../decisions/DEC-004-standards-enforcement.md) | Manual review; CODEOWNERS and branch protection are GitHub settings | Decide whether to add CODEOWNERS and require owner review |
| Designation conventions for code-level patterns | [DEC-005](../decisions/DEC-005-pattern-enforcement.md) | Factory, Builder, Strategy, Template Method, Facade, Decorator, Command, Value Object, Aggregate, Aggregate Root, CQRS, Branch by Abstraction and Optimistic Locking have no structural rule | Decide each convention (for example an annotation or naming rule) when a service declares the pattern, then add its ArchUnit rule |
| Pattern relationships with a requirement side | [DEC-005](../decisions/DEC-005-pattern-enforcement.md) | 39 of the 52 relationships cannot trigger from declarations: they are complementary, or one side is a requirement or operation such as Strong Consistency | Review them with the concrete operation, under the pattern conflict workflow |
| Consumer-driven contract testing | [DEC-005](../decisions/DEC-005-pattern-enforcement.md) | Not adopted: Pact, Spring Cloud Contract; openapi-diff and @asyncapi/diff gate breaking changes | Decide with the first service-to-service consumer |
| Dependency governance beyond banned libraries | [DEC-006](../decisions/DEC-006-architecture-tests.md), [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 | Decided (DEC-013 K23 Q2): direct dependencies must belong to an approved group (`dependencies.rego`, ARCH-DEP-001); the approved BOM is decided (DEC-013 K11 Q4) | None; adding a group changes the list |
| Transaction propagation policy | [DEC-006](../decisions/DEC-006-architecture-tests.md), [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 | Decided (Q5): only the default `REQUIRED` in production code, checked by `ARCH-TRANSACTIONS` | None; another propagation needs a decision |
| Base-image updates | [DEC-015](../decisions/DEC-015-base-image-updates.md) | Deferred: digest-pinned base images are updated by hand; the image gate (DEC-008) signals a needed update | Choose a tool (Dependabot recommended) before a service is deployed beyond the local machine |
| Tools not adopted for unselected architecture styles | [DEC-003](../decisions/DEC-003-architecture-fitness-functions.md) | Not adopted: jMolecules, Spring Modulith, SOA, reactive and batch tools | Revisit only if a service adopts one of those styles |

### Waiting for a trigger

<!-- generated:start (python3 scripts/follow-ups.py) -->

#### Summary

| Trigger | Principles | Architecture constraints | Architecture tests | Standards | Security gates | Patterns |
|---|---|---|---|---|---|---|
| [A decision adopts the rule or tool; nothing else blocks it](#decision) | 3 | 0 | 0 | 0 | 0 | 0 |
| [A service declares the pattern in architecture.json patterns (DEC-005)](#pattern-adoption) | 0 | 1 | 1 | 0 | 0 | 39 |
| [The first service exists under services/, with its build and behavior tests](#first-service) | 2 | 0 | 1 | 4 | 0 | 3 |
| [A service exposes HTTP endpoints](#http-api) | 0 | 0 | 0 | 0 | 0 | 2 |
| [A service owns a database](#database) | 1 | 0 | 0 | 2 | 0 | 0 |
| [A service publishes or consumes events](#events) | 5 | 1 | 3 | 6 | 0 | 26 |
| [A service calls another service or an external system](#remote-calls) | 5 | 1 | 1 | 3 | 0 | 0 |
| [Services interact through contracts and cross-service workflows](#service-interaction) | 1 | 0 | 1 | 0 | 0 | 4 |
| [A service authenticates and authorizes requests](#security) | 1 | 0 | 0 | 1 | 0 | 1 |
| [A service serves several tenants](#multi-tenancy) | 0 | 0 | 0 | 0 | 0 | 1 |
| [A service adds a cache](#cache) | 1 | 0 | 0 | 0 | 0 | 11 |
| [A service introduces a feature flag](#feature-flags) | 0 | 0 | 0 | 1 | 0 | 0 |
| [A service is an OpenID Connect client, such as a browser login](#identity-federation) | 0 | 0 | 0 | 1 | 0 | 0 |
| [An environment beyond this machine exists: a cluster, a GitOps controller, several environments or a log platform](#hosted-environment) | 4 | 0 | 0 | 3 | 0 | 0 |
| [A service runs in an environment where load, benchmarks, metrics and fault injection can run](#load-environment) | 13 | 0 | 0 | 2 | 0 | 2 |
| [The factory provisions services from templates or collects delivery metrics](#factory-templates) | 4 | 0 | 0 | 0 | 0 | 0 |
| [A security vulnerability in a service is fixed and needs a regression test](#security-fix) | 0 | 0 | 0 | 0 | 1 | 0 |
| **Total** | 40 | 3 | 7 | 23 | 1 | 89 |

<a id="decision"></a>

#### A decision adopts the rule or tool; nothing else blocks it

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `fundamental-engineering/design-by-contract` | not-yet-applicable | Design by Contract ([01-fundamental-engineering-principles.md](../../knowledge/principles/01-fundamental-engineering-principles.md)) | Preconditions, postconditions and invariants | Jakarta Validation; JUnit; jqwik. Property-based tests wait for a jqwik release that supports JUnit 6 (DEC-013 K11 Q7a; jqwik 1.10.2 targets JUnit Platform 1.14). |
| `data-engineering/consistency` | not-yet-applicable | Consistency ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Business invariants | jqwik; Testcontainers. Property-based invariant tests wait for a jqwik release that supports JUnit 6 (DEC-013 K11 Q7a). |
| `software-factory/human-accountability` | deferred | Human Accountability ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Mandatory approval and ownership | CODEOWNERS; branch protection. CODEOWNERS and branch protection are repository settings outside this check. |

<a id="pattern-adoption"></a>

#### A service declares the pattern in architecture.json patterns (DEC-005)

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `ARCH-019` | not-yet-applicable | Event-sourced capabilities treat the ordered event history as the source of truth, with append-only storage, optimistic concurrency and deterministic replay. |  | A service declares the pattern in architecture.json. |
| `ARCH-NAME-006` | deferred | Naming conventions ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Domain events end with Event. | ArchUnit; Checkstyle. Domain events have no designation yet (DEC-005), and the pattern catalog's example PaymentCompleted has no suffix. Decide the designation and suffix when a service declares the Domain Event pattern (DEC-006). |
| `object-oriented/factory` | deferred | Factory ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Restrict construction of designated products to factory package; test supported and unknown product types | ArchUnit; JUnit. Which products only a factory may construct needs a designation convention, decided when a service adopts the pattern. Supported and unknown product types need tests. |
| `object-oriented/builder` | deferred | Builder ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Restrict direct construction where required; assert required fields, defaults and validation | ArchUnit; JUnit. Which types may be constructed only through a builder needs a designation convention, decided when a service adopts the pattern. Required fields, defaults and validation need tests. |
| `object-oriented/strategy` | deferred | Strategy ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require implementations of strategy interface; test selection and common behavioral contract | ArchUnit; JU parameterized tests. Which interfaces are strategies needs a designation convention, decided when a service adopts the pattern. Selection and the shared behavioral contract need parameterized tests. |
| `object-oriented/template-method` | deferred | Template Method ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require declared base class and final template method if policy requires; assert step order and failure paths | ArchUnit; JUnit. Whether template methods must be final needs a designation convention, decided when a service adopts the pattern. Step order and failure paths need tests. |
| `object-oriented/facade` | deferred | Facade ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Restrict client dependencies to facade; assert orchestration contract | ArchUnit; JUnit. Which clients must depend only on a facade needs a designation convention, decided when a service adopts the pattern. The orchestration contract needs tests. |
| `object-oriented/decorator` | deferred | Decorator ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require shared interface and delegate; assert delegation and added behavior | ArchUnit; JUnit; Mockito. Which types are decorators of which interface needs a designation convention, decided when a service adopts the pattern. Delegation and added behavior need tests. |
| `object-oriented/proxy` | not-yet-applicable | Proxy ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Assert expected AOP proxy/advisor and actual interception; exercise calls through proxy, including rollback | Spring context tests; JUnit. A service relies on a Spring AOP proxy, for example `@Transactional`. Context tests call through the proxy and assert the advisor, interception and rollback. |
| `object-oriented/observer` | not-yet-applicable | Observer ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Publish event; assert registered listener receives expected event and handles failures according to policy | JUnit; Spring application-event tests. A service publishes application events. Tests publish an event and assert that registered listeners receive it and handle failures according to policy. |
| `object-oriented/chain-of-responsibility` | not-yet-applicable | Chain of Responsibility ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Assert handler order, short-circuit and continuation behavior | JUnit; MockMvc. A service defines a handler chain, such as a security filter chain. Tests, with MockMvc for HTTP, assert handler order, short-circuit and continuation. |
| `object-oriented/command` | deferred | Command ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Require command type/handler convention; assert routing, validation and effects | ArchUnit; JUnit. The command and handler convention needs a designation convention, decided when a service adopts the pattern. Routing, validation and effects need tests. |
| `application/specification` | not-yet-applicable | Specification ([02-application-design-patterns.md](../../knowledge/patterns/02-application-design-patterns.md)) | Assert composable predicates and expected query results against fixtures | JUnit; Testcontainers. A service declares the pattern in architecture.json. |
| `application/cqrs` | deferred | CQRS ([02-application-design-patterns.md](../../knowledge/patterns/02-application-design-patterns.md)) | Separate command/query interfaces; prohibit writes through query paths using read-only DB credentials where feasible; assert projection behavior | ArchUnit; Testcontainers; JUnit. A service declares the pattern in architecture.json. |
| `application/pipeline` | not-yet-applicable | Pipeline ([02-application-design-patterns.md](../../knowledge/patterns/02-application-design-patterns.md)) | Assert stage order, transformation contracts and failure/short-circuit behavior | JUnit; Mockito. A service processes data through stages. Tests assert stage order, transformation contracts and short-circuit on failure. |
| `domain-driven-design/value-object` | deferred | Value Object ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Require immutable fields/defensive copies by policy; assert value equality and invalid-value rejection | ArchUnit; JUnit; EqualsVerifier where appropriate. The immutability policy for value objects (records, defensive copies) needs a designation convention, decided when a service adopts the pattern. Value equality and invalid-value rejection need tests, with EqualsVerifier where appropriate. |
| `domain-driven-design/aggregate` | deferred | Aggregate ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Restrict mutation to root API; assert cross-member invariants and atomic persistence | ArchUnit; JUnit; Testcontainers. Which types are aggregate members, so that only the root mutates them, needs a designation convention, decided when a service adopts the pattern. Cross-member invariants and atomic persistence need tests. |
| `domain-driven-design/aggregate-root` | deferred | Aggregate Root ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Restrict external access to internal members and repository exposure to root; test invariants | ArchUnit; JUnit. Which types are aggregate roots, and that repositories expose only roots, needs a designation convention, decided when a service adopts the pattern. Invariants need tests. |
| `persistence/atomic-update` | not-yet-applicable | Atomic Update ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert concurrent updates preserve totals/invariants; inspect affected-row counts | JUnit; TC PostgreSQL; database constraints. A service declares the pattern in architecture.json. |
| `persistence/upsert` | not-yet-applicable | Upsert ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert repeated and concurrent inserts follow declared conflict policy | TC PostgreSQL; UNIQUE constraints. A service declares the pattern in architecture.json. |
| `persistence/soft-delete` | not-yet-applicable | Soft Delete ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Require deletion marker; assert deleted records excluded from all designated read paths | ArchUnit; Testcontainers; SQL migration checks. A service declares the pattern in architecture.json. |
| `persistence/batch-processing` | not-yet-applicable | Batch Processing ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert configured batch size, SQL execution counts and partial-failure policy | JUnit; Testcontainers; datasource-proxy. A service declares the pattern in architecture.json. |
| `persistence/read-replica` | not-yet-applicable | Read Replica ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Validate routing configuration and replica read-only policy; assert routing and declared lag behavior | Open Policy Agent/Conftest; integration tests with replicated DB. A service declares the pattern in architecture.json. |
| `persistence/sharding` | not-yet-applicable | Sharding ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert routing function, shard ownership and cross-shard restrictions; load balance requires operational evidence | JUnit; Testcontainers; Open Policy Agent/Conftest. A service declares the pattern in architecture.json. |
| `resilience/retry` | not-yet-applicable | Retry ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert exact attempt count, retryable exceptions and terminal behavior | JUnit; WireMock; Resilience4j. A service uses the pattern. Tests assert the exact attempt count, retryable exceptions and terminal behavior (PAT-012, PAT-016 to PAT-021, PAT-050). |
| `resilience/exponential-backoff` | not-yet-applicable | Exponential Backoff ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert delay sequence and maximum delay without real sleeping | JUnit; injected clock/scheduler. A service uses the pattern. Tests with an injected clock assert the delay sequence and maximum delay (PAT-034). |
| `resilience/jitter` | not-yet-applicable | Jitter ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert delay bounds and seeded output; not proof of fleet-wide randomness | JUnit; seeded RNG or injected random source. A service uses the pattern. Tests with a seeded random source assert delay bounds (PAT-035). |
| `resilience/bulkhead` | not-yet-applicable | Bulkhead ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Hold permits and assert excess work rejected/queued; verify separate pools or semaphores | JUnit; Resilience4j; latches. A service uses the pattern. Tests holding permits assert that excess work is rejected or queued (PAT-019, PAT-037, PAT-048). |
| `resilience/concurrency-limiter` | not-yet-applicable | Concurrency Limiter ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert maximum in-flight work, rejection and permit release after exceptions | JUnit; latches; Semaphore/Resilience4j. A service declares the pattern in architecture.json. |
| `resilience/fallback` | not-yet-applicable | Fallback ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert declared alternative result only for permitted failures; no false-success response | JUnit; WireMock. A service uses the pattern. Tests assert the alternative result only for permitted failures, with no false success (PAT-028). |
| `resilience/load-shedding` | not-yet-applicable | Load Shedding ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Saturate admission capacity and assert 429/503 and bounded outstanding work | MockMvc/WebTestClient; JUnit; latches. A service declares the pattern in architecture.json. |
| `resilience/graceful-degradation` | not-yet-applicable | Graceful Degradation ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Disable dependency and assert essential operations continue with explicit degraded behavior | JUnit; WireMock; Toxiproxy. A service uses the pattern. Tests disable a dependency and assert that essential operations continue with explicit degraded behavior. |
| `microservice/api-gateway` | not-yet-applicable | API Gateway ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Validate route/auth policy and assert forwarding, rejection and headers | Open Policy Agent/Conftest; route config tests; WireMock. A service uses the pattern. Route and authorization policies are validated, and forwarding, rejection and headers tested. |
| `microservice/service-discovery` | not-yet-applicable | Service Discovery ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Validate service references and assert DNS/service resolution in test cluster | Kubernetes schema validator (kubeconform); Open Policy Agent/Conftest; cluster integration tests. A service uses the pattern. kubeconform and policies validate service references; cluster tests assert resolution (PAT-052). |
| `microservice/client-side-load-balancing` | not-yet-applicable | Client-Side Load Balancing ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert eligible instance selection under controlled instance list and failure policy | JUnit; Spring Cloud LoadBalancer tests. A service uses the pattern. Tests assert instance selection for a controlled instance list and the failure policy. |
| `microservice/sidecar` | not-yet-applicable | Sidecar ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Require declared sidecar container/configuration and assert startup/connectivity | kubeconform; Open Policy Agent/Conftest; cluster integration tests. A service uses the pattern. Manifests declare the sidecar; cluster tests assert startup and connectivity. |
| `microservice/ambassador` | not-yet-applicable | Ambassador ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Enforce proxy configuration and egress restrictions; assert traffic uses proxy | Open Policy Agent/Conftest; cluster integration tests. A service uses the pattern. Policies enforce proxy and egress configuration; cluster tests assert traffic uses the proxy. |
| `microservice/branch-by-abstraction` | deferred | Branch by Abstraction ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Require shared abstraction; prohibit direct old/new implementation dependencies; test both branches | ArchUnit; JUnit. The shared abstraction, and the ban on direct dependencies on the old and new implementations, needs a designation convention, decided when a service adopts the pattern. Both branches need tests. |
| `microservice/leader-election` | not-yet-applicable | Leader Election ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert single active leader under tested lease scenarios and failover; test fencing where required | TC/cluster integration tests; JUnit. A service uses the pattern. Cluster tests assert a single leader under tested lease scenarios, failover and fencing. |
| `security-observability/token-relay` | not-yet-applicable | Token Relay ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert intended downstream token forwarding and no forwarding to untrusted destinations | WireMock; Spring Security integration tests. A service declares the pattern in architecture.json. |
| `security-observability/token-exchange` | not-yet-applicable | Token Exchange ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert exchange parameters, target audience, scopes and failure behavior | WireMock; integration tests with authorization server. A service declares the pattern in architecture.json. |

<a id="first-service"></a>

#### The first service exists under services/, with its build and behavior tests

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `distributed-systems/graceful-degradation` | not-yet-applicable | Graceful Degradation ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Fallback behavior | WireMock; Toxiproxy. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `observability/correlation` | not-yet-applicable | Correlation ([09-observability-principles.md](../../knowledge/principles/09-observability-principles.md)) | Request ID and event ID propagation | MockMvc; Kafka integration tests. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `ARCH-TX-005` | not-yet-applicable | Transaction boundaries ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | External network calls must not occur inside transactions unless approved. | ArchUnit; SonarQube; integration tests. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `STD-OBS-01` | not-yet-applicable | OpenTelemetry ([07-observability-standards.md](../../knowledge/standards/07-observability-standards.md)) | Required spans, resource attributes and exporter config | OTel SDK in-memory exporter; collector config validation. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `STD-OBS-02` | not-yet-applicable | W3C Trace Context ([07-observability-standards.md](../../knowledge/standards/07-observability-standards.md)) | Valid traceparent propagation across selected boundaries | OTel propagator tests; WireMock. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `STD-OBS-05` | not-yet-applicable | Correlation ID conventions ([07-observability-standards.md](../../knowledge/standards/07-observability-standards.md)) | Incoming or generated ID propagated to defined downstream calls | MockMvc; WireMock; JUnit. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `STD-TEST-04` | not-yet-applicable | End-to-end testing conventions ([08-testing-standards.md](../../knowledge/standards/08-testing-standards.md)) | Critical workflow assertions against deployed service | REST Assured; Karate. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `domain-driven-design/entity` | not-yet-applicable | Entity ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Assert identity semantics and domain invariants across state changes | JUnit; jqwik. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `security-observability/correlation-id` | not-yet-applicable | Correlation ID ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert ID created/propagated across designated request/message boundaries | MockMvc; WireMock; captured logs. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |
| `security-observability/distributed-tracing` | not-yet-applicable | Distributed Tracing ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert parent/child spans and context propagation across async and remote boundaries | OpenTelemetry SDK in-memory span exporter; JUnit. The first service exists under services/, with its build and behavior tests. That service's tests show this and are listed here as verifiers. |

<a id="http-api"></a>

#### A service exposes HTTP endpoints

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `object-oriented/state` | not-yet-applicable | State ([01-object-oriented-design-patterns.md](../../knowledge/patterns/01-object-oriented-design-patterns.md)) | Assert allowed and forbidden state transitions using explicit transition table | JU parameterized tests; jqwik. A service exposes HTTP endpoints. That service's tests show this and are listed here as verifiers. |
| `persistence/audit-trail` | not-yet-applicable | Audit Trail ([04-data-persistence-patterns.md](../../knowledge/patterns/04-data-persistence-patterns.md)) | Assert actor, timestamp and old/new data or audit event according to policy | Testcontainers; JUnit; DB constraints/triggers where used. A service exposes HTTP endpoints. That service's tests show this and are listed here as verifiers. |

<a id="database"></a>

#### A service owns a database

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `data-engineering/data-lifecycle-management` | not-yet-applicable | Data Lifecycle Management ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Retention and deletion policies | Testcontainers; SQL assertions. A service owns a database. That service's tests show this and are listed here as verifiers. |
| `STD-DB-08` | not-yet-applicable | Data retention policies ([05-database-standards.md](../../knowledge/standards/05-database-standards.md)) | Verify expiry configuration and deletion/archival using fixed clock | SQL assertions; scheduled-job tests; OPA. A service owns a database. That service's tests show this and are listed here as verifiers. |
| `STD-REL-09` | not-yet-applicable | RPO and RTO ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | Measure data loss and restoration duration | Automated backup/restore and failover drills. A service owns a database. That service's tests show this and are listed here as verifiers. |

<a id="events"></a>

#### A service publishes or consumes events

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `distributed-systems/assume-duplicate-delivery` | not-yet-applicable | Assume Duplicate Delivery ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Duplicate message handling | Kafka Testcontainers; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `distributed-systems/eventual-consistency` | not-yet-applicable | Eventual Consistency ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | State converges within a deadline | Awaitility; Testcontainers. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `distributed-systems/reliable-event-publishing` | not-yet-applicable | Reliable Event Publishing ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Event survives specified failure scenarios | Kafka and PostgreSQL Testcontainers. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `distributed-systems/ordering-awareness` | not-yet-applicable | Ordering Awareness ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Required event processing order | Kafka Testcontainers; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `performance-and-scalability/asynchronous-processing` | not-yet-applicable | Asynchronous Processing ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Asynchronous execution and completion | Awaitility; JUnit; ArchUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `ARCH-016` | not-yet-applicable | Event consumers handle duplicate delivery, delayed processing, ordering and failure recovery. |  | A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `ARCH-EVT-007` | not-yet-applicable | Event-driven architecture ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Consumers handle duplicate events correctly. | ArchUnit; AsyncAPI; Schema Registry; Testcontainers. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `ARCH-EVT-008` | not-yet-applicable | Event-driven architecture ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Consumers follow retry and dead-letter policies. | ArchUnit; AsyncAPI; Schema Registry; Testcontainers. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `ARCH-EVT-009` | not-yet-applicable | Event-driven architecture ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Database-to-message consistency follows the selected delivery pattern. | ArchUnit; AsyncAPI; Schema Registry; Testcontainers. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `STD-MSG-02` | not-yet-applicable | CloudEvents ([06-messaging-standards.md](../../knowledge/standards/06-messaging-standards.md)) | Required attributes, format and selected binding compliance | CloudEvents SDK; JSON Schema; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `STD-MSG-07` | not-yet-applicable | Delivery semantics ([06-messaging-standards.md](../../knowledge/standards/06-messaging-standards.md)) | Crash/restart and acknowledgment scenarios; duplicates/loss within test scope | Kafka/RabbitMQ Testcontainers; Toxiproxy; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `STD-MSG-08` | not-yet-applicable | Retry conventions ([06-messaging-standards.md](../../knowledge/standards/06-messaging-standards.md)) | Attempt limit, backoff, retryable errors and terminal outcome | JUnit virtual/fixed clock; broker tests. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `STD-MSG-09` | not-yet-applicable | Dead-letter conventions ([06-messaging-standards.md](../../knowledge/standards/06-messaging-standards.md)) | Exhausted messages reach expected destination with required metadata | Broker Testcontainers; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `STD-MSG-10` | not-yet-applicable | Message idempotency ([06-messaging-standards.md](../../knowledge/standards/06-messaging-standards.md)) | Duplicate delivery does not duplicate defined business side effects | Database UNIQUE constraints; broker replay tests. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `STD-MSG-11` | not-yet-applicable | Message ordering conventions ([06-messaging-standards.md](../../knowledge/standards/06-messaging-standards.md)) | Verify order per declared key/partition and retry strategy | Broker Testcontainers; JUnit sequence assertions. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `domain-driven-design/domain-event` | deferred | Domain Event ([03-domain-driven-design-patterns.md](../../knowledge/patterns/03-domain-driven-design-patterns.md)) | Require event envelope/schema and immutable payload policy; assert emitted event on valid transition | ArchUnit; JSON Schema validator; JUnit. The domain event envelope and immutable payload policy are not decided. Integration events are covered by the AsyncAPI checks. Emission on valid transitions needs tests. |
| `distributed-transaction/saga-choreography` | not-yet-applicable | Saga Choreography ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert event contracts, correlated state transitions and compensation on each declared failure path | AsyncAPI validator; TC Kafka; JUnit. A service uses the pattern. AsyncAPI contracts and broker tests assert correlated state transitions and compensation on each declared failure path (PAT-003). |
| `distributed-transaction/saga-orchestration` | not-yet-applicable | Saga Orchestration ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert transition graph, compensations, retry and restart/recovery behavior | JUnit; Testcontainers; workflow engine test harness if used. A service uses the pattern. Tests assert the transition graph, compensations, retry, and restart recovery (PAT-003). |
| `distributed-transaction/transactional-outbox` | not-yet-applicable | Transactional Outbox ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert business and outbox rows commit/rollback together; test relay crash and duplicate delivery | TC PostgreSQL + Kafka; JUnit; DB constraints. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `distributed-transaction/transactional-inbox` | not-yet-applicable | Transactional Inbox ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert durable receipt, duplicate rejection and atomic business effect or durable pending-state recovery | Testcontainers; UNIQUE constraint; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `distributed-transaction/two-phase-commit-2pc` | not-yet-applicable | Two-Phase Commit (2PC) ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Inject prepare/commit failures and assert recovery decisions and resource outcomes | XA transaction-manager integration tests; XA-capable resources. A service uses the pattern. XA integration tests inject prepare and commit failures and assert recovery decisions (PAT-009). |
| `distributed-transaction/compensating-transaction` | not-yet-applicable | Compensating Transaction ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert semantic reversal of completed steps, repeated compensation safety and failure recovery | JUnit; Testcontainers. A service uses the pattern. Tests assert semantic reversal, repeated compensation safety and failure recovery (PAT-032). |
| `distributed-transaction/idempotent-consumer` | not-yet-applicable | Idempotent Consumer ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Replay same event ID and assert one committed business effect, including concurrent duplicate deliveries | TC Kafka + DB; UNIQUE constraint; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `distributed-transaction/event-sourcing` | not-yet-applicable | Event Sourcing ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert replay reproduces aggregate state, expected stream version and append-only permissions | JUnit; jqwik; Testcontainers. A service uses the pattern. Tests assert that replay reproduces aggregate state, expected stream versions and append-only permissions (PAT-010, PAT-022, PAT-033). DEC-005 Q5 already requires the declaration to agree with `data: event-sourcing`. |
| `distributed-transaction/change-data-capture-cdc` | not-yet-applicable | Change Data Capture (CDC) ([05-distributed-transaction-patterns.md](../../knowledge/patterns/05-distributed-transaction-patterns.md)) | Assert committed changes emitted, rolled-back changes absent, restart recovery and duplicate handling | TC PostgreSQL + Debezium + broker; JUnit. A service uses the pattern. Testcontainers PostgreSQL, Debezium and broker tests assert committed changes emitted, rolled-back changes absent, restart recovery and duplicates (PAT-030). |
| `messaging/publish-subscribe` | not-yet-applicable | Publish–Subscribe ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert each independent subscriber group receives event; validate message contract | TC Kafka/RabbitMQ; AsyncAPI validator. A service uses the pattern. Broker tests assert that each subscriber group receives the event; AsyncAPI checks already validate the contract (PAT-040). |
| `messaging/competing-consumers` | not-yet-applicable | Competing Consumers ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert group/queue assignment and distribution under controlled setup; verify duplicate-safe effects | TC Kafka/RabbitMQ; JUnit. A service uses the pattern. Broker tests assert group assignment and duplicate-safe effects (PAT-013, PAT-040). |
| `messaging/producer-consumer` | not-yet-applicable | Producer–Consumer ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Restrict direct producer-to-consumer dependencies; assert contract and delivery | ArchUnit; TC broker; JUnit. A service uses the pattern. Broker tests assert contract and delivery; ARCH-ADAPTER-SEPARATION already forbids direct adapter dependencies. |
| `messaging/request-reply` | not-yet-applicable | Request–Reply ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert correlation ID, reply routing, timeout and unmatched-response behavior | TC broker; JUnit. A service uses the pattern. Broker tests assert correlation IDs, reply routing, timeouts and unmatched responses. |
| `messaging/message-router` | not-yet-applicable | Message Router ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert routing table and default/unmatched branch | JU parameterized tests; Spring Integration test support. A service uses the pattern. Parameterized tests assert the routing table and the default branch. |
| `messaging/message-filter` | not-yet-applicable | Message Filter ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert accepted/rejected fixtures and no downstream action for filtered input | JUnit; Spring Integration test support. A service uses the pattern. Tests assert accepted and rejected fixtures and no downstream action for filtered input. |
| `messaging/message-translator` | not-yet-applicable | Message Translator ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert source-to-target mapping and schema validity | JUnit; JSON Schema validator; MapStruct. A service uses the pattern. Tests assert mappings and schema validity; MapStruct mappings already fail on unmapped targets (Data Mapper). |
| `messaging/message-enricher` | not-yet-applicable | Message Enricher ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert required enriched fields and dependency failure policy | JUnit; WireMock. A service uses the pattern. Tests assert the enriched fields and the dependency failure policy. |
| `messaging/splitter` | not-yet-applicable | Splitter ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert output cardinality, correlation IDs and content preservation | JUnit. A service uses the pattern. Tests assert output cardinality, correlation IDs and content preservation. |
| `messaging/aggregator` | not-yet-applicable | Aggregator ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert grouping, completion condition, duplicate and missing-part behavior | JUnit; Testcontainers. A service uses the pattern. Tests assert grouping, completion, and duplicate and missing parts. |
| `messaging/dead-letter-queue` | not-yet-applicable | Dead Letter Queue ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Force terminal failure and assert original metadata, error context and DLQ destination | TC broker; JUnit. A service publishes or consumes events. That service's tests show this and are listed here as verifiers. |
| `messaging/retry-topic` | not-yet-applicable | Retry Topic ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert retry destination, attempt count and terminal routing; verify explicit ordering policy | TC Kafka; JUnit. A service uses the pattern. Kafka tests assert the retry destination, attempt count, terminal routing and ordering policy (PAT-020, PAT-041). |
| `messaging/claim-check` | not-yet-applicable | Claim Check ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert reference retrieval, integrity, missing payload and cleanup behavior | TC storage/broker; JUnit. A service uses the pattern. Tests assert reference retrieval, integrity, missing payloads and cleanup. |
| `messaging/fan-out` | not-yet-applicable | Fan-out ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert each declared destination receives expected message | TC broker; JUnit. A service uses the pattern. Broker tests assert that each declared destination receives the message. |
| `messaging/fan-in` | not-yet-applicable | Fan-in ([06-messaging-and-integration-patterns.md](../../knowledge/patterns/06-messaging-and-integration-patterns.md)) | Assert events from every declared input converge; verify correlation/deduplication policy | TC broker; JUnit. A service uses the pattern. Broker tests assert convergence from every declared input and the correlation policy. |
| `resilience/backpressure` | not-yet-applicable | Backpressure ([07-resilience-patterns.md](../../knowledge/patterns/07-resilience-patterns.md)) | Assert demand or bounded queue, pause/resume and overflow policy | Reactor Test StepVerifier; JUnit; TC Kafka. A service uses the pattern. StepVerifier or broker tests assert demand or bounded queues, pause and resume, and overflow policy. |

<a id="remote-calls"></a>

#### A service calls another service or an external system

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `distributed-systems/assume-partial-failure` | not-yet-applicable | Assume Partial Failure ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Dependency failure scenarios | Toxiproxy; WireMock. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `distributed-systems/controlled-retry` | not-yet-applicable | Controlled Retry ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Maximum attempts and retry behavior | WireMock; JUnit. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `distributed-systems/bulkhead-isolation` | not-yet-applicable | Bulkhead Isolation ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Resource isolation under concurrent workloads | Resilience4j; k6. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `performance-and-scalability/minimize-network-calls` | not-yet-applicable | Minimize Network Calls ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Number of downstream calls | WireMock; OpenTelemetry. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `testing/failure-path-testing` | not-yet-applicable | Failure-path Testing ([08-testing-principles.md](../../knowledge/principles/08-testing-principles.md)) | Specified error scenarios | WireMock; Toxiproxy; JaCoCo. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `ARCH-017` | not-yet-applicable | Remote calls have timeouts, and partial failures across service boundaries are handled. |  | A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `ARCH-MS-007` | not-yet-applicable | Microservices ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Service-to-service communication enforces security policies. | Pact; Spring Cloud Contract; Testcontainers; Maven Enforcer; OPA/Conftest. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `STD-REL-02` | not-yet-applicable | Retry policies ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | Max attempts, error classification and total deadline constraint | Resilience4j + JUnit; OPA. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `STD-REL-03` | not-yet-applicable | Circuit breaker policies ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | State transitions for defined failures and recovery | Resilience4j + JUnit. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |
| `STD-REL-05` | not-yet-applicable | Concurrency limiting policies ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | Max simultaneous operations and rejection/queue behavior | Resilience4j bulkhead + JUnit; k6. A service calls another service or an external system. That service's tests show this and are listed here as verifiers. |

<a id="service-interaction"></a>

#### Services interact through contracts and cross-service workflows

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `distributed-systems/distributed-transaction-management` | not-yet-applicable | Distributed Transaction Management ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Compensation and state transitions | JUnit; Testcontainers; TLA+ |
| `ARCH-MS-006` | not-yet-applicable | Microservices ([06-architecture-tests.md](../architecture/06-architecture-tests.md)) | Distributed operations follow approved consistency patterns. | Pact; Spring Cloud Contract; Testcontainers; Maven Enforcer; OPA/Conftest. Services run distributed operations: tests show the selected consistency pattern; services declare their patterns in architecture.json (DEC-005). |
| `microservice/backend-for-frontend-bff` | not-yet-applicable | Backend for Frontend (BFF) ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Enforce client-specific interface boundaries and response contracts | ArchUnit; Pact/OpenAPI tests. A service uses the pattern. Client-specific boundaries and response contracts are checked with ArchUnit and contract tests. |
| `microservice/api-composition` | not-yet-applicable | API Composition ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert aggregation, timeout and partial-failure semantics | JUnit; WireMock; contract tests. A service uses the pattern. Tests assert aggregation, timeout and partial-failure semantics. |
| `microservice/strangler-fig` | not-yet-applicable | Strangler Fig ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Assert old/new routing rules and contract compatibility; migration completion is not automatically proven | Open Policy Agent/Conftest; route tests; Pact. A service uses the pattern. Route tests and contract checks assert old and new routing; migration completion needs review. |
| `microservice/consumer-driven-contract` | not-yet-applicable | Consumer-Driven Contract ([09-microservice-patterns.md](../../knowledge/patterns/09-microservice-patterns.md)) | Verify provider against published consumer expectations; gate deployments on verified versions | Pact or Spring Cloud Contract. A service uses the pattern. Pact or Spring Cloud Contract verifies providers against consumer expectations (not adopted, DEC-005). openapi-diff and @asyncapi/diff already gate breaking changes. |

<a id="security"></a>

#### A service authenticates and authorizes requests

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `observability/business-observability` | not-yet-applicable | Business Observability ([09-observability-principles.md](../../knowledge/principles/09-observability-principles.md)) | Required business metrics | Micrometer; JUnit. A service authenticates and authorizes requests. That service's tests show this and are listed here as verifiers. |
| `STD-OBS-06` | not-yet-applicable | Metric naming conventions ([07-observability-standards.md](../../knowledge/standards/07-observability-standards.md)) | Names, tags, units and allowed cardinality dimensions | Micrometer MeterRegistry tests; promtool. A service authenticates and authorizes requests. That service's tests show this and are listed here as verifiers. |
| `security-observability/abac` | not-yet-applicable | ABAC ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert subject/resource/context policy matrix including default denial | Spring Security Test; OPA tests; JUnit. A service authenticates and authorizes requests. That service's tests show this and are listed here as verifiers. |

<a id="multi-tenancy"></a>

#### A service serves several tenants

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `security-observability/tenant-isolation` | not-yet-applicable | Tenant Isolation ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert cross-tenant access denied for read/write/query paths; test RLS under non-bypass role if used | TC PostgreSQL; Spring Security Test; ArchUnit. A service uses the pattern. Testcontainers and Spring Security tests assert cross-tenant denial for every read, write and query path. |

<a id="cache"></a>

#### A service adds a cache

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `performance-and-scalability/cache-strategically` | not-yet-applicable | Cache Strategically ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Cache hit rate, expiration and invalidation | JUnit; Micrometer; Testcontainers |
| `caching/cache-aside` | not-yet-applicable | Cache-Aside ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert hit bypasses DB; miss loads and populates cache; test invalidation | JUnit; Mockito; TC Redis. A service uses the pattern. Tests assert that a hit bypasses the store, a miss loads and populates, and invalidation (PAT-004, PAT-038, PAT-039, PAT-051). |
| `caching/read-through` | not-yet-applicable | Read-Through ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert loader ownership and miss behavior via cache API | JUnit; Caffeine LoadingCache tests. A service uses the pattern. Tests assert loader ownership and miss behavior through the cache API (PAT-004). |
| `caching/write-through` | not-yet-applicable | Write-Through ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert synchronous write completion and declared failure/consistency policy | JUnit; TC Redis + DB. A service uses the pattern. Tests assert synchronous write completion and the consistency policy (PAT-001). |
| `caching/write-behind` | not-yet-applicable | Write-Behind ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert deferred persistence, durable queue/recovery if required, flush and failure policy | JUnit; Testcontainers. A service uses the pattern. Tests assert deferred persistence, flush, recovery and failure policy (PAT-001, PAT-006). |
| `caching/refresh-ahead` | not-yet-applicable | Refresh-Ahead ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert proactive refresh before expiry even without reads; distinguish from access-triggered refresh | JUnit; injected scheduler/clock. A service uses the pattern. Tests with an injected scheduler assert refresh before expiry without reads. |
| `caching/stale-while-revalidate` | not-yet-applicable | Stale-While-Revalidate ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert stale value served while refresh runs and replacement on success | JUnit; Caffeine fake Ticker; controlled executor. A service uses the pattern. Tests with a fake ticker assert stale values served while refresh runs (PAT-007). |
| `caching/multi-level-cache` | not-yet-applicable | Multi-Level Cache ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert L1→L2→source lookup, promotion and cross-instance invalidation | JUnit; TC Redis. A service uses the pattern. Tests assert L1, L2 and source lookup, promotion and cross-instance invalidation (PAT-023). |
| `caching/cache-invalidation` | not-yet-applicable | Cache Invalidation ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert mutation invalidates/updates relevant keys; include transaction rollback and races | JUnit; Testcontainers. A service uses the pattern. Tests assert that mutations invalidate the relevant keys, including rollback and races (PAT-023). |
| `caching/singleflight` | not-yet-applicable | Singleflight ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert concurrent misses for same key trigger one load within declared local/distributed scope | JUnit; latches; Caffeine/Redis tests. A service uses the pattern. Tests with latches assert one load for concurrent misses on the same key (PAT-038). |
| `caching/negative-caching` | not-yet-applicable | Negative Caching ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert missing result cached for configured TTL; verify creation invalidates negative entry | JUnit; fake clock/Ticker. A service uses the pattern. Tests with a fake clock assert the TTL of missing results and invalidation on creation. |
| `caching/ttl-jitter` | not-yet-applicable | TTL Jitter ([08-caching-patterns.md](../../knowledge/patterns/08-caching-patterns.md)) | Assert TTL bounds and reproducible variation | JUnit; seeded RNG. A service uses the pattern. Tests with a seeded random source assert TTL bounds (PAT-039). |

<a id="feature-flags"></a>

#### A service introduces a feature flag

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `STD-CFG-06` | not-yet-applicable | Feature flag conventions ([10-configuration-standards.md](../../knowledge/standards/10-configuration-standards.md)) | Known flag keys, safe defaults and both branches tested | JUnit; flag configuration schema. Convention decided (DEC-066 K11 Q13d): boolean @ConfigurationProperties under <service>.features.*, default false, both branches tested (CFG-007). Applies when a service introduces a flag. |

<a id="identity-federation"></a>

#### A service is an OpenID Connect client, such as a browser login

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `STD-SEC-04` | not-yet-applicable | OpenID Connect ([04-security-standards.md](../../knowledge/standards/04-security-standards.md)) | Verify discovery, ID token validation, nonce/state for applicable flows | OpenID Foundation conformance suite; integration tests. factory is a resource server that validates the access tokens of an OpenID provider (DEC-016). Discovery, ID token and nonce or state checks apply to an OpenID Connect client, which the web console adds (PRD-006). |

<a id="hosted-environment"></a>

#### An environment beyond this machine exists: a cluster, a GitOps controller, several environments or a log platform

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `data-engineering/auditability` | not-yet-applicable | Auditability ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Required audit records exist | JUnit; Testcontainers. Interim policy (DEC-013 K11 Q13f): audit events are kept 1 year by the log platform; verifiable once a deployment ships logs. |
| `devops-and-delivery/gitops` | not-yet-applicable | GitOps ([10-devops-and-delivery-principles.md](../../knowledge/principles/10-devops-and-delivery-principles.md)) | Desired-state drift | Argo CD; Flux |
| `devops-and-delivery/progressive-delivery` | not-yet-applicable | Progressive Delivery ([10-devops-and-delivery-principles.md](../../knowledge/principles/10-devops-and-delivery-principles.md)) | Canary promotion conditions | Argo Rollouts; Flagger |
| `devops-and-delivery/environment-parity` | not-yet-applicable | Environment Parity ([10-devops-and-delivery-principles.md](../../knowledge/principles/10-devops-and-delivery-principles.md)) | Environment configuration differences | Helm; Conftest; configuration diff. There is one environment: the throwaway test stack and the deployment use the same Compose file and image digest (DEC-013 K28 Q3). |
| `STD-CFG-01` | not-yet-applicable | Twelve-Factor App ([10-configuration-standards.md](../../knowledge/standards/10-configuration-standards.md)) | Verify selected config, statelessness and artifact rules; not full certification | OPA; ArchUnit; CI scripts. Deployment pipelines exist: checks for build/release/run separation, statelessness and disposability. |
| `STD-DEP-04` | not-yet-applicable | Infrastructure as Code ([11-build-and-deployment-standards.md](../../knowledge/standards/11-build-and-deployment-standards.md)) | Syntax/schema, planned changes and selected policy checks | terraform validate/plan; Checkov; kubeconform. Infrastructure definitions exist: validation, planned-change review and policy checks. |
| `STD-DEP-05` | not-yet-applicable | GitOps conventions ([11-build-and-deployment-standards.md](../../knowledge/standards/11-build-and-deployment-standards.md)) | Declared vs observed state; approved deployment source | Argo CD diff/sync status; OPA. A GitOps controller manages deployments: declared versus observed state checks. |

<a id="load-environment"></a>

#### A service runs in an environment where load, benchmarks, metrics and fault injection can run

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `data-engineering/query-efficiency` | not-yet-applicable | Query Efficiency ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Execution plans and query costs | PostgreSQL EXPLAIN; pg_stat_statements |
| `data-engineering/short-transactions` | not-yet-applicable | Short Transactions ([04-data-engineering-principles.md](../../knowledge/principles/04-data-engineering-principles.md)) | Transaction duration thresholds | Micrometer; PostgreSQL monitoring |
| `distributed-systems/backpressure` | not-yet-applicable | Backpressure ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Bounded acceptance of incoming work | k6; Reactor Test |
| `distributed-systems/failure-isolation` | not-yet-applicable | Failure Isolation ([05-distributed-systems-principles.md](../../knowledge/principles/05-distributed-systems-principles.md)) | Failure propagation | Chaos Mesh; Toxiproxy |
| `performance-and-scalability/measure-before-optimizing` | not-yet-applicable | Measure Before Optimizing ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Benchmark and profiling evidence | JMH; Java Flight Recorder |
| `performance-and-scalability/bounded-resource-usage` | not-yet-applicable | Bounded Resource Usage ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Thread, connection, memory and queue limits | Conftest; Semgrep; k6 |
| `performance-and-scalability/capacity-awareness` | not-yet-applicable | Capacity Awareness ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Maximum sustainable workload under test | k6; Gatling |
| `performance-and-scalability/horizontal-scalability` | not-yet-applicable | Horizontal Scalability ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Throughput across replica counts | k6; Kubernetes integration tests |
| `performance-and-scalability/load-shedding` | not-yet-applicable | Load Shedding ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Rejection behavior during overload | k6; Gatling |
| `performance-and-scalability/avoid-hotspots` | not-yet-applicable | Avoid Hotspots ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Workload distribution | k6; Kafka metrics; Redis metrics |
| `performance-and-scalability/tail-latency-awareness` | not-yet-applicable | Tail Latency Awareness ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | p95 and p99 thresholds | k6; Prometheus |
| `performance-and-scalability/performance-regression-prevention` | not-yet-applicable | Performance Regression Prevention ([06-performance-and-scalability-principles.md](../../knowledge/principles/06-performance-and-scalability-principles.md)) | Performance against baseline | JMH; k6; Gatling |
| `observability/actionable-metrics` | not-yet-applicable | Actionable Metrics ([09-observability-principles.md](../../knowledge/principles/09-observability-principles.md)) | Required metric presence | Micrometer; Prometheus |
| `STD-TEST-06` | not-yet-applicable | Performance testing ([08-testing-standards.md](../../knowledge/standards/08-testing-standards.md)) | Thresholds for p95/p99, throughput and errors on fixed workload | k6; Gatling; JMeter. A load environment exists: k6 scripts with thresholds under performance/ (config/k6/README.md). |
| `STD-REL-06` | not-yet-applicable | Backpressure policies ([09-reliability-standards.md](../../knowledge/standards/09-reliability-standards.md)) | Demand/queue bounds and overload behavior | Reactor StepVerifier; bounded executor tests. A service queues work under load: bounded queue and overload tests. |
| `security-observability/red-method` | not-yet-applicable | RED Method ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert request rate/error/duration instruments and recording/alert rules using synthetic samples | Micrometer SimpleMeterRegistry; promtool test rules. A service uses the pattern. Micrometer tests assert rate, error and duration instruments; promtool tests the rules. |
| `security-observability/use-method` | not-yet-applicable | USE Method ([10-security-and-observability-patterns.md](../../knowledge/patterns/10-security-and-observability-patterns.md)) | Assert utilization/saturation/error metric presence and rules; production coverage needs review | Micrometer; promtool test rules. A service uses the pattern. Micrometer tests assert utilization, saturation and error metrics; promtool tests the rules. |

<a id="factory-templates"></a>

#### The factory provisions services from templates or collects delivery metrics

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `software-factory/reusability` | deferred | Reusability ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Approved reusable components | Maven Dependency Plugin; ArchUnit. No approved-component rules are adopted. |
| `software-factory/self-service` | not-yet-applicable | Self-Service ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Automated provisioning workflows | Backstage Scaffolder; template tests |
| `software-factory/golden-path` | not-yet-applicable | Golden Path ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Approved project structures | Cookiecutter; Copier; OpenRewrite |
| `software-factory/continuous-improvement` | not-yet-applicable | Continuous Improvement ([11-software-factory-principles.md](../../knowledge/principles/11-software-factory-principles.md)) | Engineering performance indicators | DORA metrics; CI reports |

<a id="security-fix"></a>

#### A security vulnerability in a service is fixed and needs a regression test

| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |
|---|---|---|---|---|
| `SEC-20` | not-yet-applicable | Security regression ([16-security-gates.md](../standards/16-security-gates.md)) | Previously fixed vulnerability reproduced | JUnit; Testcontainers. The first security fix: its regression test is tagged with the vulnerability ID and the rule is added to this catalog (DEC-008 Q8). |

#### Running without a gate

These checks run and report, but no threshold makes them fail.

| ID | Principle, constraint, test, standard, gate or pattern | Verify | Tools and remaining scope |
|---|---|---|---|
| `fundamental-engineering/dry` | DRY ([01-fundamental-engineering-principles.md](../../knowledge/principles/01-fundamental-engineering-principles.md)) | Code duplication | PMD CPD; SonarQube. Whether similar code represents the same business knowledge. SonarQube also measures duplication, but whether its server Quality Gate fails on it depends on that gate's conditions. |
| `testing/test-behavior-not-implementation` | Test Behavior, Not Implementation ([08-testing-principles.md](../../knowledge/principles/08-testing-principles.md)) | Behavioral assertions and restricted mocking patterns | PIT; ArchUnit. Mocking patterns are not restricted. |
| `testing/regression-prevention` | Regression Prevention ([08-testing-principles.md](../../knowledge/principles/08-testing-principles.md)) | Previously specified behavior remains correct | JUnit; PIT. Report-only unless a service decides thresholds (DEC-001). |
| `STD-TEST-08` | Code coverage requirements ([08-testing-standards.md](../../knowledge/standards/08-testing-standards.md)) | Enforce line/branch thresholds; mutation score if selected | JaCoCo check; PIT (optional mutation testing). No factory-wide threshold is decided (DEC-001); a service may set one through a decided record. |

<!-- generated:end -->

## Trade-offs

A generated list cannot drift from the registries and costs nothing to keep current.
Grouping by trigger shows what becomes possible after each milestone, but a trigger is a
coarse signal: an entry may need several things at once, and its candidate tools are
options from the supplied catalogs, not adopted choices.

## Anti-patterns

- Leaving an entry `not-yet-applicable` after its trigger has happened.
- Treating a candidate tool listed here as adopted, without a decision.
- Editing the generated tables by hand instead of the registries.
- Marking an entry `enforced` from a fixture alone, before a service exercises it.

## Verification

- `python3 scripts/follow-ups.py --check` fails when the generated tables do not match
  the registries. It runs in CI.
- `python3 scripts/check-principles.py` and
  `python3 scripts/check-architecture-registry.py` require a known `trigger` on every
  deferred and not-yet-applicable entry.
- When a trigger happens, review its group and record the outcome for each entry: a new
  state, a decision, or a reason it still cannot apply.
