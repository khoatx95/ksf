# 6. Architecture tests

## What

The architecture test catalog lists deterministic architecture rules for Spring Boot
services, each with a stable ID such as `ARCH-LAYER-001`. It comes from the catalog the
user supplied ("Spring Boot Architecture Tests"). The IDs and rule texts below are kept
as supplied; they are this repository's conventions, not official Spring standards.

The [architecture test registry](../../config/architecture/tests.json) maps every rule
to the checks that enforce it, or to why it is not checked yet. The checks were adopted
in [DEC-006](../decisions/DEC-006-architecture-tests.md), on top of the fitness functions
of [DEC-003](../decisions/DEC-003-architecture-fitness-functions.md) and the pattern
rules of [DEC-005](../decisions/DEC-005-pattern-enforcement.md).

## Why

Architecture tests turn the [code architecture](01-code-architecture.md) and the
[application architecture](02-application-architecture.md) into checks that fail on the
change that breaks them. Rule IDs make each failure traceable to a written rule.
Structural tests verify dependencies, placement and names. Runtime behavior,
authorization, transaction consistency and data ownership need contract, integration
and security tests, which the registry records as not yet applicable.

## Where

| Level | Verification | Tools in this repository | Runs in |
|---|---|---|---|
| L1 | Source structure | Checkstyle, PMD | `check-style.sh`, `check-structure.sh` |
| L2 | Build dependencies | Maven Enforcer, Conftest | Each service build, `check-policies.sh` |
| L3 | Architectural dependencies | ArchUnit | `check-architecture.sh` |
| L4 | Module boundaries | ArchUnit (services are the modules) | `check-architecture.sh` |
| L5 | API and event contracts | Spectral, openapi-diff, @asyncapi/diff | `check-api.sh` |
| L6 | Runtime architecture behavior | Testcontainers and service tests | Not yet applicable |
| L7 | Deployment policies | Conftest | Not yet applicable |

The ArchUnit rules are in `tools/archunit`; their rule IDs and what each rejects are
listed in the [ArchUnit guide](../../config/archunit/README.md). One ArchUnit rule can
cover several catalog IDs; the registry records which.

## When

The catalog selects rules by architecture profile. This repository's profile is
microservices as the system style and hexagonal inside each service, so every category
applies:

| Category | Applies here as |
|---|---|
| Layers, packages, naming, cycles, framework isolation, dependency injection | Rules for every Java service |
| Module boundaries | Each service is a module: `ARCH-SERVICE-ISOLATION` forbids any code dependency between services. Spring Modulith is not adopted |
| Persistence, transactions | Rules for every service; the database rules apply once a service owns a database |
| API, events | Conditional: services with HTTP endpoints or events |
| Security, microservices | Partly structural; the rest applies once services authenticate, interact and deploy |
| External dependencies | Every service build |

Consult the registry when adding a service, changing a rule or adding an architecture
test. Layered, Clean and Modular Monolith profiles are not selected (DEC-003).

## How

### Layer architecture

Catalog tools: ArchUnit.

| ID | Rule |
|---|---|
| ARCH-LAYER-001 | Domain must not depend on application. |
| ARCH-LAYER-002 | Domain must not depend on adapters. |
| ARCH-LAYER-003 | Application must not depend on adapters. |
| ARCH-LAYER-004 | Inbound adapters must not depend on outbound adapters. |
| ARCH-LAYER-005 | Outbound adapters must not depend on inbound adapters. |
| ARCH-LAYER-006 | Controllers must not directly access persistence repositories. |
| ARCH-LAYER-007 | Application must access infrastructure through outbound ports. |

### Package structure

Catalog tools: ArchUnit.

| ID | Rule |
|---|---|
| ARCH-PKG-001 | Controllers reside in web adapters. |
| ARCH-PKG-002 | Use case implementations reside in application packages. |
| ARCH-PKG-003 | Domain models reside in domain packages. |
| ARCH-PKG-004 | JPA entities reside in persistence adapters. |
| ARCH-PKG-005 | Kafka consumers reside in messaging adapters. |
| ARCH-PKG-006 | Configuration classes reside in approved configuration packages. |
| ARCH-PKG-007 | Repository ports reside in outbound port packages. |

### Naming conventions

Catalog tools: ArchUnit, Checkstyle.

| ID | Rule |
|---|---|
| ARCH-NAME-001 | Controllers end with Controller. |
| ARCH-NAME-002 | Use case interfaces end with UseCase. |
| ARCH-NAME-003 | Repository interfaces end with Repository. |
| ARCH-NAME-004 | Persistence entities end with Entity. |
| ARCH-NAME-005 | Kafka consumers end with Consumer. |
| ARCH-NAME-006 | Domain events end with Event. |
| ARCH-NAME-007 | Configuration classes end with Config. |
| ARCH-NAME-008 | Mapper interfaces end with Mapper. |

### Cyclic dependencies

Catalog tools: ArchUnit, Spring Modulith, Spring context tests.

| ID | Rule |
|---|---|
| ARCH-CYCLE-001 | Business modules must not have cyclic dependencies. |
| ARCH-CYCLE-002 | Architectural layers must not have cyclic dependencies. |
| ARCH-CYCLE-003 | Packages within a defined scope must not form cycles. |
| ARCH-CYCLE-004 | Spring beans must not have circular dependencies. |

### Module boundaries

Catalog tools: Spring Modulith, ArchUnit.

| ID | Rule |
|---|---|
| ARCH-MOD-001 | Modules communicate through exposed APIs. |
| ARCH-MOD-002 | Modules must not access other modules' internal classes. |
| ARCH-MOD-003 | Modules must not directly access other modules' repositories. |
| ARCH-MOD-004 | Module dependencies must be explicitly allowed. |
| ARCH-MOD-005 | Shared modules must not depend on business modules. |
| ARCH-MOD-006 | Module implementation details remain encapsulated. |

### Framework isolation

Catalog tools: ArchUnit.

| ID | Rule |
|---|---|
| ARCH-FW-001 | Domain must not depend on Spring Framework. |
| ARCH-FW-002 | Domain must not depend on Spring Data. |
| ARCH-FW-003 | Domain must not depend on JPA or Hibernate. |
| ARCH-FW-004 | Domain must not depend on Kafka. |
| ARCH-FW-005 | Domain must not depend on Redis. |
| ARCH-FW-006 | Domain must not depend on HTTP clients. |
| ARCH-FW-007 | Domain must not depend on serialization frameworks. |

### Dependency injection

Catalog tools: ArchUnit, PMD.

| ID | Rule |
|---|---|
| ARCH-DI-001 | Spring components must not use field injection. |
| ARCH-DI-002 | Application services depend on outbound ports rather than adapter implementations. |
| ARCH-DI-003 | Controllers depend on approved application interfaces. |
| ARCH-DI-004 | Infrastructure implementations implement corresponding ports. |
| ARCH-DI-005 | Business components must not use ApplicationContext as a service locator. |
| ARCH-DI-006 | Spring components must not directly instantiate managed dependencies. |

### Persistence architecture

Catalog tools: ArchUnit, integration tests, database permission checks.

| ID | Rule |
|---|---|
| ARCH-DB-001 | Controllers must not access repositories directly. |
| ARCH-DB-002 | Domain must not access EntityManager. |
| ARCH-DB-003 | Application must not access JdbcTemplate directly. |
| ARCH-DB-004 | JPA entities must not be exposed through controllers. |
| ARCH-DB-005 | Database-specific implementations reside in persistence adapters. |
| ARCH-DB-006 | Spring Data repositories must not reside in the domain. |
| ARCH-DB-007 | Database access occurs through approved repository abstractions. |
| ARCH-DB-008 | Services must not directly access databases owned by other services. |

### Transaction boundaries

Catalog tools: ArchUnit, SonarQube, integration tests.

| ID | Rule |
|---|---|
| ARCH-TX-001 | Controllers must not declare transactions. |
| ARCH-TX-002 | Domain services must not declare Spring transactions. |
| ARCH-TX-003 | Transaction boundaries reside in approved layers. |
| ARCH-TX-004 | Transactional methods avoid ineffective proxy-based self-invocation. |
| ARCH-TX-005 | External network calls must not occur inside transactions unless approved. |
| ARCH-TX-006 | Transaction propagation follows approved policies. |

### API architecture

Catalog tools: ArchUnit, Spectral, OpenAPI Diff, MockMvc.

| ID | Rule |
|---|---|
| ARCH-API-001 | Controllers expose approved response DTOs. |
| ARCH-API-002 | Controllers must not expose persistence entities. |
| ARCH-API-003 | API request models reside in approved packages. |
| ARCH-API-004 | REST endpoints follow versioning policies. |
| ARCH-API-005 | Exception handling uses approved mechanisms. |
| ARCH-API-006 | Public APIs comply with OpenAPI specifications. |
| ARCH-API-007 | API changes must not introduce unapproved breaking changes. |
| ARCH-API-008 | Controllers delegate business operations to application services. |

### Security architecture

Catalog tools: ArchUnit, Semgrep, Spring Security Test, Testcontainers.

| ID | Rule |
|---|---|
| ARCH-SEC-001 | Protected endpoints enforce authorization. |
| ARCH-SEC-002 | Public endpoints are explicitly approved. |
| ARCH-SEC-003 | Security configuration resides in designated packages. |
| ARCH-SEC-004 | Authentication uses approved security components. |
| ARCH-SEC-005 | Cryptographic operations use approved implementations. |
| ARCH-SEC-006 | Tenant-owned resources enforce tenant isolation. |
| ARCH-SEC-007 | Components must not bypass authorization mechanisms. |

### Event-driven architecture

Catalog tools: ArchUnit, AsyncAPI, Schema Registry, Testcontainers.

| ID | Rule |
|---|---|
| ARCH-EVT-001 | Kafka consumers reside in inbound adapters. |
| ARCH-EVT-002 | Kafka publishers reside in outbound adapters. |
| ARCH-EVT-003 | Application services publish through approved ports. |
| ARCH-EVT-004 | Domain events must not depend on transport-specific classes. |
| ARCH-EVT-005 | Events conform to registered schemas. |
| ARCH-EVT-006 | Event schema changes preserve required compatibility. |
| ARCH-EVT-007 | Consumers handle duplicate events correctly. |
| ARCH-EVT-008 | Consumers follow retry and dead-letter policies. |
| ARCH-EVT-009 | Database-to-message consistency follows the selected delivery pattern. |

### External dependencies

Catalog tools: Maven Enforcer, ArchUnit, OWASP Dependency-Check, Trivy, ORT.

| ID | Rule |
|---|---|
| ARCH-DEP-001 | Only approved libraries may be used. |
| ARCH-DEP-002 | Banned dependencies must not be imported. |
| ARCH-DEP-003 | Dependency versions follow the approved BOM. |
| ARCH-DEP-004 | Dependency convergence is enforced where required. |
| ARCH-DEP-005 | Circular Maven module dependencies must not exist. |
| ARCH-DEP-006 | Libraries satisfy vulnerability policies. |
| ARCH-DEP-007 | Libraries satisfy license policies. |

### Microservices

Catalog tools: Pact, Spring Cloud Contract, Testcontainers, Maven Enforcer, OPA/Conftest.

| ID | Rule |
|---|---|
| ARCH-MS-001 | Services own their data boundaries. |
| ARCH-MS-002 | Services communicate through approved protocols. |
| ARCH-MS-003 | Service interactions comply with published contracts. |
| ARCH-MS-004 | Services must not import another service's internal implementation. |
| ARCH-MS-005 | Synchronous external calls have timeouts. |
| ARCH-MS-006 | Distributed operations follow approved consistency patterns. |
| ARCH-MS-007 | Service-to-service communication enforces security policies. |
| ARCH-MS-008 | Service deployments comply with infrastructure policies. |

## Trade-offs

Hand-written ArchUnit rules with stable IDs give precise failures and need no rule
interpreter, but each rule needs fixtures and maintenance. The catalog's YAML rule
format and generator are not adopted; the registry maps the catalog IDs to the rules
instead. Annotation checks match names, so application-defined meta-annotations and
runtime behavior stay outside the structural checks.

## Anti-patterns

- Treating an annotation or placement check as proof of runtime security or
  transaction behavior.
- Adding a rule without its catalog ID in the registry, or marking a catalog rule
  checked because a related rule exists.
- Running a second tool for a rule that an adopted check already enforces.
- Moving code out of a scanned package to pass a rule.

## Verification

- Run `python3 scripts/check-architecture-registry.py`. It also checks that every rule
  above has exactly one entry in [tests.json](../../config/architecture/tests.json), with
  the same text, a valid state and existing checks that run in CI, and that every
  ArchUnit rule ID in `ComponentRules` is used.
- `python3 scripts/test-architecture.py` and `./scripts/check-architecture.sh` run the
  ArchUnit regression tests, including `ComponentRulesTest`. `test-policies` and
  `test-maven-enforcer` cover the Conftest and Enforcer rules.
- These results say nothing about services until services exist under `services/`.
