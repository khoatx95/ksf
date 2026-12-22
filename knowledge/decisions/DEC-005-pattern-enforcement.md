# DEC-005: Deterministic verification of engineering patterns

## What

Decide which deterministic checks verify the engineering patterns in
`knowledge/patterns/` 01–10, based on the catalog the user supplied ("Spring Boot
Engineering Patterns — Deterministic Enforcement Catalog").

- Status: decided
- Conflict / relationship IDs: [PAT-043](../patterns/12-pattern-conflicts.md#complementary-relationships) (Ports and Adapters and Dependency Injection), [PAT-047](../patterns/12-pattern-conflicts.md#potentially-redundant-combinations) (Repository and generic DAO), and the relationship catalog PAT-001 to PAT-052 as a whole (Q5)
- Opened: 2026-12-02
- Decided: 2026-12-02
- Decision maker: repository owner (user), in the session that requested the tooling
- Supersedes / superseded by: none

## Why

The user asked to set up deterministic tools that verify the pattern knowledge. The
catalog maps each of the 117 patterns in ten groups to candidate tools, a rule, and a
coverage label:

- **S**: a structural or configuration invariant that can be checked statically;
- **B**: behavior asserted for specified test cases;
- **P**: partial, proxy or environment-dependent evidence.

Its own interpretation says the tools are candidates, not installed checks, and that
frameworks enable patterns without proving their correct adoption.

Unlike standards, patterns are not mandatory. The
[pattern catalog](../patterns/11-software-factory-pattern-catalog.md) calls its
adoption levels proposals, and lists "turning proposed adoption levels into global
requirements" as an anti-pattern. A pattern check can therefore be unconditional only
when the [code architecture](../architecture/01-code-architecture.md) already requires
the pattern. Otherwise it applies when a service adopts the pattern.

Confirmed facts:

- Already enforced for every Java service by DEC-001 and DEC-003:
  - Ports and Adapters, through the hexagonal ArchUnit rules (`ARCH-*`);
  - Dependency Injection, through `CODE-EXPLICIT-DEPENDENCIES` (no field or method
    injection);
  - framework, persistence and transport types kept out of the core
    (`ARCH-CORE-INDEPENDENCE`), which covers Domain Service and the core side of the
    Anti-Corruption Layer;
  - service isolation and no package cycles, part of Bounded Context;
  - Gitleaks and Semgrep secret rules, part of Secret Rotation and Externalized
    Configuration;
  - OpenAPI and AsyncAPI linting and breaking-change checks.
- Gaps in the current rules:
  - Persistence APIs are forbidden only in the core. A class in `adapter.in` may
    declare a JPA `@Entity` or call a Spring Data repository, which bypasses the
    Service Layer and can leak entities into API signatures.
  - `ARCH-PORT-INTERFACES` requires ports to be interfaces. Nothing checks that every
    port has an implementation in the layer that owns it.
  - Field injection is forbidden, but a Spring singleton may still declare a
    non-final field, which is shared mutable state across requests.
- `services/` is empty. Almost every B and P rule needs a running service, database,
  broker, cluster or load environment.
- The [pattern conflicts catalog](../patterns/12-pattern-conflicts.md) records 52
  relationships in Markdown only. Its Verification section says an automated validator
  must keep relationship IDs, scope, conditions and links to approved decisions, and
  must not turn suggestions into unconditional errors.

## Where

- Shared ArchUnit rules: `tools/archunit` (run by `scripts/check-architecture.sh`).
- Conftest policies and the services inventory: `config/conftest/policy`,
  `scripts/services-inventory.py`.
- Semgrep rules: `config/semgrep/rules`.
- Each service's `architecture.json` (Q5).
- Repository CI: `.github/workflows/`.

## When

Decide before the first service is added. Revisit when a check proves too noisy, a
service needs an exception, or a service adopts a pattern whose structural rule needs a
convention that does not exist yet.

## How

### Work that does not depend on this decision

- A pattern verification registry, `config/patterns/registry.json`. Each row of the
  pattern tables in documents 01–10 gets one entry, with the catalog's coverage label,
  tools and rule, and a state: enforced, not yet applicable (with a trigger), deferred,
  or manual. A validator fails when a pattern has no entry, or an entry names a check
  that does not exist. Not-yet-applicable and deferred entries appear in the
  [verification follow-ups](../follow-ups/01-verification-follow-ups.md).
- A machine-readable copy of the 52 relationships, `config/patterns/relationships.json`.
  The validator fails when it and the Markdown catalog disagree on an ID, a type or a
  pair.

### Not adopted by default

| Catalog item | Reason |
|---|---|
| Spring Modulith (Ports and Adapters, Bounded Context) | Not adopted in DEC-004; ArchUnit already checks the boundaries |
| Pact or Spring Cloud Contract (Consumer-Driven Contract, BFF, Strangler Fig) | No consumer exists; openapi-diff and @asyncapi/diff gate breaking changes |
| Testcontainers, WireMock, Toxiproxy, jqwik, EqualsVerifier, Awaitility, Spring Security Test, StepVerifier | Test libraries a service picks with its behavior tests; recorded as not yet applicable |
| kubeconform, promtool, OPA deployment policies | No deployment manifests or alert rules exist |
| Naming or annotation conventions for Factory, Builder, Strategy, Template Method, Command, Value Object, Domain Event, Aggregate Root | Each needs a designation convention; recorded as deferred until a service adopts the pattern |

### Recommendation and question

Five questions. Answer each one separately.

**Q1. Should persistence APIs be allowed only in outbound adapters (`adapter.out`) and
`bootstrap`?**

- **Yes (recommended):** a new ArchUnit rule `PATTERN-PERSISTENCE-ADAPTER` fails any
  class outside `adapter.out` and `bootstrap` that depends on JPA (`jakarta.persistence`,
  `javax.persistence`), Hibernate ORM (`org.hibernate`, except `org.hibernate.validator`),
  JDBC (`java.sql`, `javax.sql`, `org.springframework.jdbc`), `org.springframework.orm`,
  or Spring Data repository and store modules. `org.springframework.data.domain`
  (`Pageable`, `Sort`) stays allowed in web adapters. This verifies the structural part
  of Repository, Service Layer and DTO: controllers cannot reach persistence directly,
  and entities cannot appear in inbound adapter signatures.
- **No:** these patterns stay partly verified by the dependency direction rules only.

**Q2. Should every port have an implementation in the layer that owns it (PAT-043)?**

- **Yes (recommended):** a new ArchUnit rule `PATTERN-PORT-IMPLEMENTATIONS` fails when
  an interface in `application.port.in` has no concrete implementing class in
  `application.service`, or one in `application.port.out` has none in `adapter.out`.
  A lambda in `bootstrap` does not count: adapters are classes in `adapter.out`. This
  verifies "adapters implement declared ports" for Adapter, Ports and Adapters and
  Application Service.
- **No:** an unimplemented port is found only when the application starts.

**Q3. Should Spring singleton beans be free of non-final instance fields?**

- **Yes (recommended):** a new ArchUnit rule `PATTERN-STATELESS-SINGLETON` fails a class
  annotated `@Component`, `@Service`, `@Repository`, `@Controller`, `@RestController`,
  `@ControllerAdvice`, `@RestControllerAdvice` or `@Configuration` that declares a
  non-static, non-final field. Classes annotated `@Scope`, `@RequestScope`,
  `@SessionScope` or `@ConfigurationProperties` are exempt. This catches the Singleton
  anti-pattern "shared mutable singleton state". A final field can still refer to a
  mutable object, so concurrency contracts stay a review item.
- **No:** singleton state stays a review concern.

**Q4. When a service uses MapStruct, should unmapped target fields fail compilation?**

- **Yes (recommended):** MapStruct stays optional.
  - A Conftest policy fails a service whose build has `org.mapstruct:mapstruct-processor`
    (as a processor path or a dependency) without the compiler argument
    `-Amapstruct.unmappedTargetPolicy=ERROR`.
  - A Semgrep rule fails `unmappedTargetPolicy = ReportingPolicy.IGNORE` or `WARN` in
    `@Mapper`, `@MapperConfig` or `@BeanMapping`, which would override the argument.

  This is the catalog's Data Mapper rule. Semantic conversions still need tests.
- **No:** mapping completeness stays a test concern.

**Q5. Should each service declare the patterns it adopts, so that conflicting
combinations need a recorded decision?**

- **Yes (recommended):**
  - `architecture.json` gets a required `patterns` list of pattern registry IDs (it
    may be empty).
  - A check fails an unknown ID.
  - It also fails when two declared patterns have a mutually exclusive, conflicting,
    conditional or redundant relationship (for example PAT-016 Retry and Circuit
    Breaker) and the service does not cite a decided record for that relationship. The
    citation is `patternDecisions: [{"relationship": "PAT-016", "decision":
    "knowledge/decisions/DEC-NNN-....md"}]`. The record contains the same scope in a
    `pattern-decision` block, as PMD exceptions do.
  - Complementary pairs need nothing. `data: ["event-sourcing"]` and the Event Sourcing
    pattern must agree.

  This automates the conflict workflow without forbidding any pair. It cannot see
  patterns that a service uses but does not declare, or relationships whose
  counterpart is a requirement such as Strong Consistency.
- **No:** pattern combinations stay a review concern under the existing decision
  workflow.

### User decision

The user answered Yes to Q1–Q5, each time the recommended answer. No further rationale
was given.

**Q1, persistence in adapters.** ArchUnit rule `PATTERN-PERSISTENCE-ADAPTER`: only
`adapter.out` and `bootstrap` may depend on these namespaces (exact package and
descendants):

- `jakarta.persistence`, `javax.persistence`;
- `org.hibernate`, except `org.hibernate.validator`;
- `java.sql`, `javax.sql`, `org.springframework.jdbc`, `org.springframework.orm`;
- `org.springframework.data.repository`, `.jpa`, `.jdbc`, `.r2dbc`, `.mongodb`,
  `.redis`, `.cassandra`, `.elasticsearch` and `.neo4j` under `org.springframework.data`.

The core already rejects these through `ARCH-CORE-INDEPENDENCE`; the new rule adds
`adapter.in`. `org.springframework.data.domain` stays allowed.

**Q2, port implementations.** ArchUnit rule `PATTERN-PORT-IMPLEMENTATIONS`: every
interface in `application.port.in` is implemented, directly or through a sub-interface,
by a concrete class in `application.service`; every interface in `application.port.out`
by one in `adapter.out`. Each service's ports are matched within that service.

**Q3, stateless singletons.** ArchUnit rule `PATTERN-STATELESS-SINGLETON`: a class
annotated with one of the Spring stereotypes listed in Q3 must not declare a non-static,
non-final, non-synthetic field. The exemptions are those listed in Q3. Annotations are
matched by name, as the principle rules do, so stereotypes meta-annotated by an
application's own annotation are not recognized.

**Q4, MapStruct.** A Conftest rule in `config/conftest/policy/patterns.rego` fails a
`pom.xml` that declares `org.mapstruct:mapstruct-processor` as a processor path or a
dependency, unless that pom or the service's root pom passes
`-Amapstruct.unmappedTargetPolicy=ERROR` to the compiler. The Semgrep rule
`kbi.java.mapstruct-unmapped-target-policy` fails `unmappedTargetPolicy =
ReportingPolicy.IGNORE` or `WARN`.

**Q5, declared patterns.** `architecture.json` requires `patterns`, a list of IDs from
`config/patterns/registry.json`, and accepts `patternDecisions`. Conftest
(`patterns.rego`) fails:

- an unknown pattern ID;
- two declared patterns that a mutually exclusive, conflicting, conditional or
  redundant relationship connects, without a citation for that relationship;
- a citation whose record is not decided, or does not contain the scope in a
  code block labeled `pattern-decision`. The block holds JSON such as
  `{"service": "orders", "relationship": "PAT-016"}`. This record contains no such
  block, so it approves no combination;

- a citation for a relationship the declared patterns do not trigger;
- `data` containing `event-sourcing` without the Event Sourcing pattern, or the
  reverse.

Only relationships whose two sides are cataloged patterns can trigger. Those with a
requirement or operation on one side, such as PAT-006 Write-Behind and Strong
Consistency, stay review items.

## Trade-offs

- Q1–Q3 add bytecode rules that run in the existing ArchUnit evaluation, with no new
  tool. Each rule can reject a legitimate design, for example a reporting adapter that
  reads with JDBC from `adapter.in`. Such cases go through the scoped exception
  workflow.
- Q4 constrains MapStruct only when a service already chose it.
- Q5 adds a declaration that every service maintains. The check is only as complete as
  the declaration, but it turns the relationship catalog into a gate instead of a
  document.
- Most patterns stay not yet applicable. That is accurate: their rules are behavioral
  tests of a running service.

## Anti-patterns

- Making a pattern mandatory because the catalog lists a tool for it.
- Marking a pattern enforced because a framework supports it.
- Rejecting a pattern pair outright, when the catalog says compatibility depends on
  scope.
- Inventing naming conventions for patterns no service uses yet.

## Verification

Each adopted check needs passing and failing fixtures, a self-test and a CI job. The
pattern registry maps each pattern to its check, or to why it is not yet verified.

Evidence recorded on 2026-12-02, run locally with JDK 21.0.8 and Maven 3.9.11. The
`pattern-verification.yml` workflow had not yet run on GitHub.

| Question | Self-test | Shows |
|---|---|---|
| Q1–Q3 | `PatternRulesTest` (6 tests), run by `./scripts/check-architecture.sh` and `python3 scripts/test-architecture.py` | Persistence types in inbound adapters fail, while `Pageable` and Hibernate Validator pass; ports without an implementation in their layer fail (wrong layer, abstract class, lambda in `bootstrap`, another service); mutable fields in singleton beans fail, scoped and `@ConfigurationProperties` beans pass |
| Q4 | `python3 scripts/test-semgrep.py`, `python3 scripts/test-policies.py` | `IGNORE` and `WARN` policies in `@Mapper`, `@MapperConfig` and `@BeanMapping` are found; a MapStruct processor without the compiler argument fails, and passes once the root pom sets it |
| Q5 | `python3 scripts/test-policies.py` (with 51 Conftest unit tests) | A missing `patterns` field, an unknown ID, a conditional pair without a citation, a citation of a record without the service's scope, stale citations and Event Sourcing mismatches fail; complementary pairs and requirement-side relationships pass |
| Registry | `python3 scripts/test-pattern-registry.py` | Uncovered, unknown and doubly cited rows, wrong IDs, unused ArchUnit pattern rules, relationship drift and gates outside CI fail |

`python3 scripts/check-pattern-registry.py` reports 117 patterns: 14 enforced, 14
deferred and 89 not yet applicable. It also reports 52 relationships, 13 of which can
trigger from declarations.

These checks also passed: the principle, architecture and standards registry
validators and their self-tests, `scripts/check-docs.py`, `scripts/test-docs.py`, and
`scripts/follow-ups.py --check`. The service-level checks (`check-policies.sh`,
`check-architecture.sh`, `check-semgrep.sh`, `check-structure.sh`, `check-style.sh`)
pass or skip because `services/` has no application yet, so they say nothing about
services.
