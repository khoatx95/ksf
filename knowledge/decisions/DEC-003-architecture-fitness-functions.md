# DEC-003: Architecture fitness functions

## What

Decide which additional deterministic checks enforce the selected architectures in
`knowledge/architecture/`:

- Hexagonal code architecture;
- Microservices application architecture;
- Request-Response and Event-Driven communication;
- CRUD and Event Sourcing data architecture.

- Status: decided
- Conflict / relationship IDs: [STC-050](../standards/13-standard-conflicts.md) (OpenAPI and AsyncAPI), [STC-051](../standards/13-standard-conflicts.md) (AsyncAPI and CloudEvents), [STC-062](../standards/13-standard-conflicts.md) (Maven and Gradle, added by this decision)
- Opened: 2026-12-02
- Decided: 2026-12-02
- Decision maker: repository owner (user), in the session that requested the tooling
- Supersedes / superseded by: Q3 superseded in part by
  [DEC-011](DEC-011-event-payload-checks.md): payload schema changes that break the other side of a
  channel fail instead of being reported only

## Why

The user asked to set up deterministic tools that ensure the architecture knowledge
holds, using the supplied catalog "Spring Boot Architecture Enforcement". That
catalog maps architectures to tools and fitness functions across seven verification
levels: specification, source, build, contract, integration, deployment and runtime.
Its governing principle is that every mandatory architectural constraint has an
executable fitness function or an explicitly documented manual review.

Confirmed requirements and facts:

- The [code architecture](../architecture/01-code-architecture.md) dependency table is
  already enforced by the shared ArchUnit suite (`HexagonalRules`). This covers:
  - responsibility packages and dependency direction;
  - bootstrap isolation and port contracts;
  - core independence from frameworks and I/O;
  - adapter separation and service isolation.
- API contracts are validated by Spectral. Breaking OpenAPI changes fail under
  [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md).
- The knowledge does not currently forbid package cycles inside a service, does not
  require a per-service declaration of communication or data architecture, and does
  not name an event-contract format beyond the
  [messaging standards](../standards/06-messaging-standards.md) list (AsyncAPI,
  CloudEvents, Avro/JSON Schema/Protobuf).
- `services/` is empty. Integration, deployment and runtime fitness functions need
  running services:
  - Pact, Testcontainers and database permissions;
  - PostgreSQL RLS, Toxiproxy and k6.
- Applications may build with Maven or Gradle; no build tool is selected.

Versions checked on 2026-12-02:

- Spectral 6.17.1 (already pinned): its rulesets include `spectral:asyncapi` for
  AsyncAPI 2.x and 3.0.
- @asyncapi/diff 0.6.1.
- AsyncAPI CLI 6.3.1, which needs Node.js 24.11 or later.
- maven-enforcer-plugin 3.7.0.
- ArchUnit 1.5.1 (already pinned).

Compatibility of @asyncapi/diff with AsyncAPI 3.0 documents has not been tested.

## Where

- The shared ArchUnit suite: `tools/archunit`, `config/archunit`.
- Service registration (`services/<name>/architecture.json`) and Conftest policies:
  `config/conftest`.
- API and event contracts under `services/<name>/api/`.
- CI: `.github/workflows/`.
- The architecture documents in `knowledge/architecture/`.

## When

Decide before the first service is added. Revisit when a service needs another
architecture style, a build tool is selected, or a check proves too noisy.

## How

### Work that does not depend on this decision

- An architecture fitness-function registry, `config/architecture/registry.json`:
  every mandatory constraint in `knowledge/architecture/` maps to an executable check
  or to a documented manual review, with its verification level and state. A
  validator fails when a constraint in the knowledge tables has no entry, or when an
  entry names a rule or check that does not exist.
- Stable rule IDs (`ARCH-*`) in the existing ArchUnit hexagonal violations, so the
  registry and reports can trace each finding to its constraint. Behavior does not
  change.

### Not adopted by default

These are left out unless you say otherwise, because the catalog lists them for
architectures this repository has not selected, or because an adopted tool already
covers them:

| Catalog item | Reason |
|---|---|
| Layered, Clean, Onion, Vertical Slice rules | Not the selected code architecture |
| Spring Modulith | Modular Monolith is not selected |
| SOA tools (WSDL/XSD, Camel Test, Spring Cloud Contract) | SOA is not selected |
| jMolecules | Adds a library to the core; package roles are already enforced by ArchUnit |
| oasdiff | openapi-diff (DEC-001, DEC-002) already covers OpenAPI compatibility |
| BlockHound, StepVerifier, Spring Batch Test | Reactive and batch styles are not selected |

These are recorded in the registry as not yet applicable until services exist:

- Pact;
- Testcontainers ownership tests;
- PostgreSQL permissions and RLS;
- Schema Registry;
- jqwik, Toxiproxy and k6.

### Recommendation and question

Four questions. Answer each one separately.

**Q1. Should ArchUnit fail when packages inside one service depend on each other in a
cycle (for example `domain.model.order` and `domain.model.customer` referring to each
other)?**

- **Yes (recommended):** a package-level cycle check (ArchUnit slices) runs for every
  service. The code architecture document gains the rule "no dependency cycles between
  packages". Classes within one package may still refer to each other.
- **No:** only the existing dependency table applies. Cycles between layers are
  already impossible, but cycles within a layer are allowed.

**Q2. Should each service declare its communication styles and data models in
`architecture.json`, with a policy check failing when the declaration, the code
and the contracts disagree?**

- **Yes (recommended):** `architecture.json` gains:
  - `"communication"`: a list of `request-response` and/or `event-driven`;
  - `"data"`: a list of `crud` and/or `event-sourcing`.

  Conftest then requires:
  - request-response: an OpenAPI contract under `api/`;
  - event-driven: an event contract under `api/` (see Q3);
  - no inbound web adapter package without request-response;
  - no messaging adapter package without event-driven.

  Event Sourcing has no static check yet; it is recorded as a manual review.
- **No:** `architecture.json` stays as it is (ArchUnit registration only). Contracts
  are checked when present, but nothing requires them.

**Q3. Should event contracts be AsyncAPI documents under `services/<name>/api/`,
checked like OpenAPI contracts?**

- **Yes, validate and gate breaking changes (recommended):**
  - Spectral (already pinned) validates them with `spectral:asyncapi`, and errors fail.
  - @asyncapi/diff compares each one with its base version. Breaking changes fail
    under the same rules as DEC-002 Q2: a new major-version document or a decided
    approval.
  - Adoption depends on fixtures proving that @asyncapi/diff classifies AsyncAPI 3.0
    changes correctly. If it does not, breaking changes stay report-only and this
    record is updated.
- **Validate only:** Spectral validation fails on errors; breaking changes are reported
  only.
- **No:** no event-contract format is selected yet.

**Q4. Should Java services be required to build with Maven, so that Maven Enforcer
can ban dependencies at build time?**

- **No, defer (recommended):** the build tool is chosen with the first service.
  ArchUnit already rejects framework, persistence and transport packages in the core,
  and cross-service implementation dependencies, at the bytecode level. Build-level
  rules (banned artifacts, no SNAPSHOT releases, dependency convergence, the required
  Java version) wait for that choice.
- **Yes:** Java services must use the Maven wrapper. A shared Enforcer configuration
  (maven-enforcer-plugin 3.7.0) is required in each service build and checked by a
  policy. Gradle is not allowed without a new decision.

### User decision

The user answered:

- Q1: Yes.
- Q2: Yes.
- Q3: Validate and gate.
- Q4: Yes. This was against the recommendation to defer.

No further rationale was given.

**Q1, package cycles.** ArchUnit rejects dependency cycles between packages of one
service (rule `ARCH-NO-PACKAGE-CYCLES`). Classes in the same package may refer to each
other. The [code architecture](../architecture/01-code-architecture.md) states the
rule.

**Q2, architecture declaration.** `services/<name>/architecture.json` gains two
required lists:

- `communication`: the styles the service takes part in.
  - `request-response` means it serves HTTP endpoints.
  - `event-driven` means it publishes or consumes events.
- `data`: the data architectures of the capabilities it owns, `crud` and/or
  `event-sourcing`. The list is empty for a service that owns no data.

Conftest rejects disagreement:

- `request-response` requires an OpenAPI contract under `api/`. An OpenAPI contract
  requires `request-response`.
- `event-driven` requires an AsyncAPI contract under `api/`. An AsyncAPI contract
  requires `event-driven`.
- An `adapter.in.web` package requires `request-response`.
- An `adapter.in.messaging` or `adapter.out.messaging` package requires
  `event-driven`.
- An `adapter.out.persistence` package requires a non-empty `data` list.

A service that only calls other services' HTTP APIs (`adapter.out.client`) needs no
contract of its own. Whether a capability really is event sourced remains a manual
review. A JSON Schema, `config/schemas/architecture.schema.json`, validates the file.

**Q3, event contracts.** Event contracts are AsyncAPI documents under `api/`.

- Spectral validates them with `spectral:asyncapi`, and errors fail.
- @asyncapi/diff compares each one with its base version. Breaking changes fail under
  the DEC-002 Q2 rules: a new major-version document, or an approval in
  `config/spectral/breaking-changes.json` cited by a decided record.
- Condition: the gate is adopted only if fixtures show that @asyncapi/diff classifies
  AsyncAPI 3.0 changes. Otherwise breaking changes stay report-only, and this record
  states so.

Fixture result on 2026-12-02, with @asyncapi/diff 0.6.1 on AsyncAPI 3.0 documents
after resolving local `$ref`s:

- Classified as breaking, and gated:
  - a changed channel address;
  - removed channels, operations and messages;
  - a changed operation action;
  - a changed message content type.
- Classified as non-breaking: added descriptions.
- Left unclassified: every payload schema change, including a removed property, a
  changed type, a new required field, and an added optional property.

Applying the condition, the gate covers the changes the tool classifies as breaking.
Unclassified changes are reported as `UNCLASSIFIED`, for review, and do not fail;
payload compatibility is therefore report-only. Failing on every unclassified change
would also reject compatible payload additions. Making payload schema changes blocking
needs a further decision, for example a payload schema compatibility check or a schema
registry. [DEC-011](DEC-011-event-payload-checks.md) Q2 made them blocking with
direction-aware payload rules.

**Q4, Maven.** Java services build with the Maven wrapper:

- `pom.xml`, `mvnw` and `.mvn/wrapper/maven-wrapper.properties` are required, and
  Gradle build files are rejected.
- The `buildCommand` in `architecture.json` starts with `./mvnw`.
- Each service's root `pom.xml` declares maven-enforcer-plugin 3.7.0 with an `enforce`
  execution. That execution loads the shared rules through
  `<externalRules><location>${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml</location></externalRules>`.
- The configuration must not skip the check or disable failure.

The shared rules are the build-level rules named in the question:

- No SNAPSHOT dependencies (`requireReleaseDeps`).
- Dependency convergence (`dependencyConvergence`).
- Java version `[21,)`. This minimum is not a new choice: CI and the shared ArchUnit
  verifier compile services with JDK 21.

Banned artifacts:

- No service may depend on another service's Maven artifacts. Conftest checks this,
  because only the repository knows every service's coordinates.
- No other artifact is banned until a decision names it.

Conditions:

- A rule that proves unusable on a standard Spring Boot service, for example
  dependency convergence, is not silently dropped. It is reported, and this record
  is updated.
- Gradle needs a new decision. This decision supersedes the Gradle template in the
  [ArchUnit guide](../../config/archunit/README.md).

## Trade-offs

| Answer | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Yes | Prevents tangled packages inside a layer, which the dependency table cannot see | Bidirectional domain associations must be restructured or placed in one package | Adds an acyclic-dependency requirement to the code architecture |
| Q1 No | No new constraint | Cycles within the domain or adapters can grow unnoticed | Unchanged |
| Q2 Yes | Ties the declared architecture to code and contracts, as in the catalog's specification-driven enforcement | One more registration field per service. Declarations need updating when a service adopts a new style | Communication architecture becomes checkable per service |
| Q2 No | Simpler registration | A service can expose HTTP or messaging without a contract | Communication architecture stays manual review |
| Q3 Yes, gate | Event consumers get the same compatibility protection as API consumers | @asyncapi/diff maturity for AsyncAPI 3.0 is unproven; extra Node dependency | Event contracts and compatibility become enforced |
| Q3 Validate only | Contract validity without compatibility risk from an unproven tool | Breaking event changes can reach consumers if no one reads the report | Validity enforced, compatibility report-only |
| Q3 No | Nothing to maintain | Event contracts are unverified | Event-Driven Architecture verification stays manual |
| Q4 No | Keeps Maven and Gradle open | No build-level dependency bans yet | Bytecode-level bans only |
| Q4 Yes | Build-time bans and convergence checks | Excludes Gradle. Needs a shared Enforcer configuration in every service build | Build-level dependency rules enforced |

## Anti-patterns

- Adopting every catalog tool regardless of the selected architectures.
- Marking a constraint enforced when only a fixture passes and no service exists.
- Declaring an architecture in `architecture.json` that the code does not follow.
- Adding a cycle or contract rule without failing fixtures.

## Verification

Each adopted check needs passing and failing fixtures, a self-test and a CI job. The
architecture registry maps each constraint to its check or manual review.

Implementation:

- [architecture verification](../architecture/05-architecture-verification.md);
- the [registry](../../config/architecture/registry.json);
- the [Maven guide](../../config/maven/README.md);
- [architecture.rego](../../config/conftest/policy/architecture.rego) and
  [build.rego](../../config/conftest/policy/build.rego);
- `PackageCycles`, and the `ARCH-*` IDs in `HexagonalRules`;
- `scripts/api-compatibility.py` with `tools/asyncapi-diff`;
- the [verification follow-ups](../follow-ups/01-verification-follow-ups.md).

Evidence from a local run on 2026-12-02 (macOS x86_64, JDK 21, Maven 3.9.11, Node.js
24), all passing:

- `test-architecture`: 43 ArchUnit tests, including 5 in `PackageCyclesTest`, plus the
  runner tests.
- `test-policies`: 23 Rego unit tests and the runner cases.
- `test-api`, with AsyncAPI validation, breaking, kind and unclassified-payload cases.
- `test-maven-enforcer`. A Spring Boot 4.1.3 service with the web, JPA, actuator and
  test starters also passed the shared rules.
- `test-architecture-registry`, `test-principles` and `test-sonarqube`.
- `check-architecture-registry`: 19 constraints, 14 enforced and 5 not yet
  applicable.
- `check-principles` and `follow-ups --check`.

The real `check-architecture`, `check-policies` and `check-api` runs skip or pass
trivially, because `services/` has no applications. The fixtures show that the checks
work; they are not evidence about any service. The new CI jobs have not run on GitHub
yet.
