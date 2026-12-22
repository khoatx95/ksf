# 1. Code architecture

## What

Hexagonal Architecture organizes each service around business logic and explicit ports to external capabilities.

## Why

It keeps transport, storage, and framework choices from defining business behavior.

## Where

The domain and application form the core; inbound and outbound adapters connect it to clients and infrastructure.

| Component | Responsibility |
|---|---|
| Domain | Business models, rules, and invariants |
| Application | Use cases and orchestration of domain behavior |
| Inbound ports | Operations exposed by the application |
| Inbound adapters | Invoke use cases from REST requests, messages, or scheduled jobs |
| Outbound ports | Contracts for persistence and external capabilities required by the application |
| Outbound adapters | Implement outbound ports using databases, messaging systems, or external APIs |

### Source structure

Applications live under `services/<application-name>/`. For Java applications,
use the package structure below under the application's chosen base package.
`<base-package-path>` represents its directory path, for example
`com/example/ingestion`; it is not a literal folder name or a required namespace.

```text
services/<application-name>/
├── README.md
├── pom.xml, mvnw, .mvn/            # Maven build and wrapper (DEC-003)
└── src/
    ├── main/
    │   ├── java/<base-package-path>/
    │   │   ├── domain/
    │   │   │   ├── model/                 # Entities, value objects, domain events
    │   │   │   ├── service/               # Business rules spanning domain objects
    │   │   │   └── exception/             # Business failures
    │   │   ├── application/
    │   │   │   ├── port/
    │   │   │   │   ├── in/                # Use-case interfaces
    │   │   │   │   └── out/               # Required external capabilities
    │   │   │   ├── service/               # Use-case implementations
    │   │   │   │   └── ports/             # Port bundles passed to the services (records)
    │   │   │   └── model/                 # Technology-neutral models, one folder per kind:
    │   │   │       ├── command/           # Commands
    │   │   │       ├── query/             # Queries and paging cursors
    │   │   │       ├── result/            # Use-case results
    │   │   │       ├── event/             # Application events, such as security events
    │   │   │       └── identity/          # The acting caller and authenticated user
    │   │   ├── adapter/
    │   │   │   ├── in/
    │   │   │   │   ├── web/               # HTTP adapter, one folder per role:
    │   │   │   │   │   ├── controller/    # HTTP controllers
    │   │   │   │   │   ├── dto/           # Records of the HTTP bodies:
    │   │   │   │   │   │   ├── request/   # Request bodies
    │   │   │   │   │   │   └── response/  # Response bodies
    │   │   │   │   │   ├── error/         # Problem Details error handling
    │   │   │   │   │   ├── filter/        # Servlet filters
    │   │   │   │   │   ├── mapping/       # Request-to-model mapping helpers
    │   │   │   │   │   └── security/      # Token issuing and validation
    │   │   │   │   ├── messaging/         # Message consumers and input mapping
    │   │   │   │   └── scheduling/        # Scheduled triggers
    │   │   │   └── out/
    │   │   │       ├── persistence/       # Storage, one folder per role:
    │   │   │       │   ├── adapter/       # Outbound port implementations
    │   │   │       │   ├── entity/        # Storage models (JPA entities)
    │   │   │       │   ├── mapping/       # Domain-to-storage mapping
    │   │   │       │   └── repository/    # Repositories (Spring Data)
    │   │   │       ├── messaging/         # Message publication and output mapping
    │   │   │       └── client/            # External API clients
    │   │   └── bootstrap/                # Entry point, configuration, wiring
    │   │       └── properties/           # Typed configuration properties (records)
    │   └── resources/                    # Runtime configuration and resources
    └── test/
        ├── java/<base-package-path>/
        │   ├── domain/                   # Domain unit tests
        │   ├── application/              # Use cases tested through ports
        │   ├── adapter/                  # Adapter integration/contract tests (*IT)
        │   ├── bootstrap/                # Wiring and startup tests (*IT)
        │   └── architecture/             # Package/dependency boundary tests
        └── resources/                    # Test configuration and fixtures
```

Integration tests (`*IT`, run by Maven Failsafe) stay in this layout, under the role
they exercise; they do not get a separate `integration/` tree. Each carries the rule IDs it
verifies as JUnit tags ([integration tests](../standards/15-integration-tests.md),
[DEC-007](../decisions/DEC-007-integration-tests.md) Q7).

Create only packages required by implemented behavior. The tree describes where
code belongs; it does not require empty directories, every adapter type, or a
domain service for every entity. Group related features below these package
boundaries when useful. Avoid a catch-all `common` package that hides ownership.
Keep generated sources in build output directories.

Java applications build with Maven through the Maven wrapper and load the shared
[Maven Enforcer rules](../../config/maven/README.md); Gradle needs a new decision
([DEC-003](../decisions/DEC-003-architecture-fitness-functions.md)).

For a multi-module application, use `src/main/java` and `src/test/java` within
each module and preserve these package roles and dependency directions across
modules. Describe the modules and their build/test commands in the application's
README. A different source layout requires a scoped decision and corresponding
updates to source discovery and architecture checks.

## When

Use **Hexagonal Architecture (Ports and Adapters)** to organize code within each service. Apply this selected architecture when adding use cases or integrations.

## How

Keep business logic independent of transport protocols, persistence technologies, and external systems. Define ports at the application boundary and implement infrastructure integrations through adapters.

Source-code dependencies point toward the application and domain. The core defines the contracts it needs without depending on adapter implementations.

### Dependency rules

The following table describes permitted dependencies between application packages.
It does not prohibit ordinary JDK dependencies or libraries that preserve the
stated boundaries. The core must not use transport, persistence, or framework
types in its implementation or public contracts.

| Package | Permitted dependencies inside the application | Restrictions |
|---|---|---|
| `domain` | Other domain code | No application, adapter, bootstrap, Spring, persistence, or transport dependencies |
| `application.model` | Domain types and other application models | No services, adapter types, or framework payloads |
| `application.port.in` and `application.port.out` | Domain and application models | Define contracts in the core; do not expose implementation or framework types |
| `application.service` | Domain, application models, and ports | Implement inbound ports; invoke external capabilities through outbound ports |
| `adapter.in` | Inbound ports, application models, and domain types used by those contracts | No application service implementations or outbound adapters; delegate business behavior to use cases |
| `adapter.out` | Outbound ports, application models, and domain | Implement outbound ports; keep technical SDKs, storage models, and wire formats here |
| `bootstrap` | Core and adapters as needed for assembly | Construct and connect implementations; do not implement business rules |

An adapter may depend on its own implementation details. It must not invoke
another adapter to bypass a use case or core-owned port. No other package depends
on `bootstrap`. Packages of one service must not depend on each other in a cycle;
classes within one package may refer to each other
([DEC-003](../decisions/DEC-003-architecture-fitness-functions.md)). Place types that
must refer to each other in the same package, or remove one direction of the
dependency. Do not import another service's implementation packages or access
its tables; use its published contracts, as required by the
[application architecture](02-application-architecture.md).

```mermaid
flowchart LR
    inbound[adapter.in] --> inport[application.port.in]
    usecase[application.service] --> inport
    usecase --> domain[domain]
    usecase --> outport[application.port.out]
    outbound[adapter.out] --> outport
    bootstrap[bootstrap] --> inbound
    bootstrap --> usecase
    bootstrap --> outbound
```

Arrows show source dependencies, including interface implementation. At runtime,
a use case calls an outbound port and the wired adapter executes the operation;
the use case still has no source dependency on that adapter.

### Implementing a use case

For an ingestion operation, `adapter.in.web.IngestionController` maps an HTTP
request to `application.model.IngestEventCommand` and calls
`application.port.in.IngestEventUseCase`. An
`application.service.EventService` implements that port, applies domain
rules, and calls `application.port.out.EventStore`. An
`adapter.out.persistence.EventStoreAdapter` implements storage and maps between
domain objects and persistence models. `bootstrap` supplies the concrete adapter
to the use-case constructor and wires the inbound adapter to the inbound port.
These names illustrate responsibilities; they do not create an application.

### Where record types live

Each record has its own file, in the record folder of its layer
([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K3):

- `domain/model`: value objects and aggregates.
- `application/model`, in `command`, `query`, `result`, `event` and `identity`: commands, queries
  and results, including those of a single use case. A
  record cannot be nested in a port interface: ports contain only interfaces
  (`ARCH-PORT-INTERFACES`).
- `application/service/ports`: records that bundle outbound ports for the services' constructors.
  They depend on ports, so they cannot live in `application/model`.
- `adapter/in/web/dto/request` and `adapter/in/web/dto/response`: request and response bodies of
  the HTTP API.
- `bootstrap/properties`: typed configuration properties.

A record that only configures one class, such as the settings of a token issuer, may be nested in
that class. Do not collect unrelated records in a holder class.

The web adapter groups its classes by role in the folders above
([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K3). Its folders depend on each other in one
direction only: `controller` on `dto`, `mapping` and `security`; `security` on `filter`;
`filter` on `error`. ArchUnit's package-cycle rule (`ARCH-NO-PACKAGE-CYCLES`) checks it.

The persistence adapter and the application models are grouped the same way. In persistence,
`adapter` depends on `repository`, `entity` and `mapping`; `repository` and `mapping` depend on
`entity`. In the application models, `command`, `query` and `result` depend on `identity`, and
`result` on `query`. The entity and repository scans of the persistence configuration name the
`entity` and `repository` folders.

### Grouping application services by resource

Group application services by the resource they manage, not by operation
([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K2):

- One service per resource implements the inbound ports of that resource. For example,
  `EventService` implements `IngestEventUseCase` and `GetEventUseCase`.
- Inbound ports stay one per operation, so each inbound adapter depends only on the operations
  it calls.
- When a resource service would exceed the PMD class-size limits, move cohesive steps into
  package-private helpers in `application.service`. A helper has no inbound port and no public
  API; the resource service stays the only entry point.
- `bootstrap` declares one bean per resource service, and Spring injects it wherever one of its
  ports is required.

Name tests after the behavior they cover, such as `PasswordLoginTest`, or after the resource
service.

Keep transport validation and error serialization in inbound adapters, business
invariants in the domain, and orchestration in application services. Define
transaction semantics at the use-case boundary; keep framework-specific wiring
outside the core. Place Spring configuration and bean assembly in `bootstrap`,
and framework-specific controllers, persistence entities, or client types in
their adapters. A catalog example using `@Service` or Spring Data does not by
itself authorize framework dependencies in the core. Resolve any required
exception through the existing decision workflow before implementing it.

## Trade-offs

Ports enable isolated testing and adapter replacement; interfaces and mapping add code and may be excessive if drawn around every trivial operation.

## Anti-patterns

Allowing the domain to import an adapter, putting business rules in controllers, and creating ports without a meaningful boundary.

Other common mistakes are injecting an application service implementation into
a controller, returning HTTP or database types from a port, using persistence
entities as domain models, putting business logic in bootstrap configuration,
and treating a correctly named package as proof of a correct dependency boundary.

## Verification

Inspect source dependencies, test use cases without real adapters where appropriate, and verify adapter contracts through integration tests.

- Check package declarations and file paths against the source structure and
  review imports, annotations, signatures, inheritance, and calls against the
  dependency rules. Folder names alone do not establish compliance.
- When introducing an application build, add executable architecture tests
  to its normal verification command and CI. Register Java applications with the
  [shared ArchUnit verifier](../../config/archunit/README.md) and run
  `./scripts/check-architecture.sh`; extend it for additional scoped constraints.
  Cover core
  independence, allowed package dependencies, bootstrap isolation, and service
  boundaries. Include evidence that forbidden dependencies cause the checks to
  fail, and update coverage when introducing packages or modules.
- Test domain invariants directly and use cases with test implementations of
  outbound ports; verify adapter mapping and contracts with the appropriate
  integration tests. Verify assembly through startup or wiring tests.
- Run `./scripts/check-structure.sh` for production Java changes. The current
  PMD rules detect responsibility-related design signals; they do not enforce
  this dependency table or verify all knowledge requirements. The shared ArchUnit
  suite enforces package responsibilities, dependency direction, known technical
  dependencies in the core, and registered service boundaries. It includes
  passing/failing regression fixtures, and it checks every registered application
  (none exists yet). An empty-tree
  skip is not a pass for an application's architecture. Runtime behavior and
  libraries outside the configured technical namespaces still require review.
- Every constraint above maps to a fitness function or a documented manual review
  in the [architecture registry](05-architecture-verification.md), including the
  package-cycle rule (`ARCH-NO-PACKAGE-CYCLES`). The
  [architecture test catalog](06-architecture-tests.md) adds checked rules for
  component placement, names, wiring and transaction boundaries.
- Follow the [root agent workflow](../../AGENTS.md) and
  [services instructions](../../services/AGENTS.md), and record needed exceptions
  in [scoped decisions](../decisions/README.md) before applying them.
