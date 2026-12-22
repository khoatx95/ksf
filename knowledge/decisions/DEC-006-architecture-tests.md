# DEC-006: Architecture test catalog for Spring Boot services

## What

Decide which architecture tests from the catalog the user supplied ("Spring Boot
Architecture Tests") are adopted for services under `services/`, and how each catalog
rule ID maps to a check.

- Status: decided
- Conflict / relationship IDs: none (fitness function choices); builds on
  [DEC-003](DEC-003-architecture-fitness-functions.md) and tightens
  [DEC-005](DEC-005-pattern-enforcement.md) Q1
- Opened: 2026-12-02
- Decided: 2026-12-02
- Decision maker: repository owner (user), in the session that requested the tooling
- Supersedes / superseded by: supersedes the scope of [DEC-005](DEC-005-pattern-enforcement.md) Q1 for outbound adapters (persistence only in `adapter.out.persistence`)

## Why

The catalog lists 98 rules in 14 categories (layers, packages, naming, cycles, modules,
framework isolation, dependency injection, persistence, transactions, API, security,
events, external dependencies, microservices). It gives each a stable ID such as
`ARCH-LAYER-001`, and says that rules are selected by profile. This repository's profile
is microservices for the system and hexagonal inside each service
([code architecture](../architecture/01-code-architecture.md)). Layered, Clean and
Modular Monolith rules are not selected (DEC-003).

Confirmed facts:

- Already enforced (DEC-001, DEC-003, DEC-005):
  - layers, framework isolation, cycles and service isolation: `ARCH-DEPENDENCY-DIRECTION`,
    `ARCH-CORE-INDEPENDENCE`, `ARCH-NO-PACKAGE-CYCLES`, `ARCH-SERVICE-ISOLATION`;
  - no field injection: `CODE-EXPLICIT-DEPENDENCIES`;
  - no persistence types in inbound adapters, and implemented ports:
    `PATTERN-PERSISTENCE-ADAPTER`, `PATTERN-PORT-IMPLEMENTATIONS`;
  - error handling, OpenAPI and AsyncAPI linting and breaking changes;
  - dependency convergence, Trivy vulnerabilities, no cross-service artifacts.
- The code architecture already documents where components belong: controllers in
  `adapter.in.web`, consumers in `adapter.in.messaging`, storage in
  `adapter.out.persistence`, publication in `adapter.out.messaging`, and "Spring
  configuration and bean assembly in `bootstrap`". Nothing checks these placements.
- It also says "Define transaction semantics at the use-case boundary; keep
  framework-specific wiring outside the core". Spring is forbidden in the core, so a
  `@Transactional` can only sit in adapters or `bootstrap`. Nothing checks where.
- The forbidden core namespaces lack some that the catalog names: Redisson
  (`org.redisson`), Jackson 3 (`tools.jackson`, used by Spring Boot 4), Gson and JSON-B
  or JSON-P (`jakarta.json`, `javax.json`).
- `services/` is empty. Security, event-processing, runtime and deployment rules need
  running services.

## Where

- Shared ArchUnit rules: `tools/archunit` (`./scripts/check-architecture.sh`).
- Spring configuration policy: `config/conftest/policy/config.rego`.
- Shared Maven Enforcer rules: `config/maven/enforcer-rules.xml`.
- The catalog and its mapping: `knowledge/architecture/06-architecture-tests.md`,
  `config/architecture/tests.json`.

## When

Decide before the first service is added. Revisit when a rule proves too strict for a
real service, or when a not-yet-applicable rule's trigger arrives.

## How

### Work that does not depend on this decision

- The catalog becomes knowledge document `06-architecture-tests.md`, with the rule IDs
  unchanged. A registry `config/architecture/tests.json` maps each rule to its checks,
  or to its state: not yet applicable (with a trigger), deferred (with what is
  undecided), or manual. The architecture registry validator also checks it.
  Waiting rules appear in the verification follow-ups.
- `ARCH-CORE-INDEPENDENCE` gains `org.redisson`, `tools.jackson`, `com.google.gson`,
  `jakarta.json` and `javax.json`. The namespace list says to extend it when an SDK
  appears, and the catalog names these namespaces in ARCH-FW-005 and ARCH-FW-007.

### Not adopted by default

| Catalog item | Reason |
|---|---|
| Spring Modulith, jMolecules (ARCH-MOD, ARCH-CYCLE-001) | Not adopted (DEC-003); services are the modules, and `ARCH-SERVICE-ISOLATION` forbids any code dependency between them |
| Pact, Spring Cloud Contract, Schema Registry (ARCH-MS-003, ARCH-EVT-005) | Not yet applicable until services interact |
| OWASP Dependency-Check, ORT (ARCH-DEP-006, ARCH-DEP-007) | Trivy already gates vulnerabilities; a license policy needs its own decision |
| A YAML rule interpreter or generator (catalog section 5) | Rules stay hand-written ArchUnit code with stable IDs; the registry maps catalog IDs to them |
| ARCH-NAME-006 (domain events end with `Event`) | Domain events have no designation yet (DEC-005), and the pattern catalog's example `PaymentCompleted` has no suffix |

### Recommendation and question

Six questions. Answer each one separately.

**Q1. Should components be checked against the adapter group that owns them?**

- **Yes (recommended):** a new ArchUnit rule `ARCH-COMPONENT-PLACEMENT`:
  - `@Controller` and `@RestController` classes only in `adapter.in.web`
    (ARCH-PKG-001);
  - JPA mapping types (`@Entity`, `@Embeddable`, `@MappedSuperclass`) and the
    persistence APIs of DEC-005 Q1 only in `adapter.out.persistence` and `bootstrap`
    (ARCH-PKG-004, ARCH-DB-005, ARCH-DB-007). This tightens DEC-005 Q1, which allows
    them anywhere in `adapter.out`;
  - message listeners (`@KafkaListener`, `@KafkaHandler`, `@RabbitListener`,
    `@JmsListener`) only in `adapter.in.messaging` (ARCH-PKG-005, ARCH-EVT-001);
  - message producers (`KafkaTemplate`, the Kafka `Producer`, `RabbitTemplate`,
    `JmsTemplate`, `StreamBridge`) only in `adapter.out.messaging` and `bootstrap`
    (ARCH-EVT-002);
  - inbound port implementations only in `application.service`, and outbound port
    implementations only in `adapter.out` (ARCH-PKG-002, ARCH-DI-004).
- **No:** placement stays documented but unchecked.

**Q2. Should Spring configuration live only in `bootstrap`?**

- **Yes (recommended):** `ARCH-COMPONENT-PLACEMENT` also fails a class annotated
  `@Configuration`, `@SpringBootApplication`, `@EnableWebSecurity` or
  `@EnableMethodSecurity`, or declaring `@Bean` methods, outside `bootstrap`
  (ARCH-PKG-006, ARCH-SEC-003). The code architecture already says so. A web adapter's
  MVC customization then moves to `bootstrap`.
- **No:** configuration classes may sit in the adapter they configure.

**Q3. Should these naming conventions be enforced?**

| ID | Classes | Name ends with |
|---|---|---|
| ARCH-NAME-001 | `@Controller`, `@RestController` | `Controller` |
| ARCH-NAME-002 | Interfaces in `application.port.in` | `UseCase` |
| ARCH-NAME-003 | Spring Data repository interfaces | `Repository` |
| ARCH-NAME-004 | JPA `@Entity` classes | `Entity` |
| ARCH-NAME-005 | Classes with message listener methods | `Consumer` |
| ARCH-NAME-007 | `@Configuration` classes, except `@SpringBootApplication` | `Config` |
| ARCH-NAME-008 | MapStruct `@Mapper` types | `Mapper` |

- **Yes (recommended):** a new ArchUnit rule `ARCH-NAMING` checks the table. The code
  architecture's example `IngestEventUseCase` already follows ARCH-NAME-002. Names make
  roles visible in reviews and stack traces.
- **No:** names stay a review concern.

**Q4. Should Spring wiring stay in `bootstrap`, without service locators or circular
bean references?**

- **Yes (recommended):**
  - A new ArchUnit rule `ARCH-WIRING` fails code outside `bootstrap` that depends on
    `ApplicationContext`, `BeanFactory`, `ApplicationContextAware` or `BeanFactoryAware`
    (ARCH-DI-005).
  - It also fails code outside `bootstrap` that constructs an `application.service`
    class or a Spring stereotype class (ARCH-DI-006).
  - `config.rego` fails `spring.main.allow-circular-references: true`, which would
    re-enable what Spring Boot rejects by default (ARCH-CYCLE-004).
- **No:** wiring stays a review concern; Spring Boot's default still rejects cycles at
  startup.

**Q5. Should transaction boundaries be restricted to `adapter.out.persistence` and
`bootstrap`?**

- **Yes (recommended):** a new ArchUnit rule `ARCH-TRANSACTIONS`:
  - Spring and Jakarta `@Transactional`, `TransactionTemplate` and the transaction
    manager types only in `adapter.out.persistence` and `bootstrap` (ARCH-TX-001 to
    ARCH-TX-003). `bootstrap` is where a use case gets its transaction at the use-case
    boundary; controllers and consumers never declare one.
  - No call from a class to its own `@Transactional` method, which bypasses the proxy
    (ARCH-TX-004).

  Annotations are matched by name, so custom composed annotations are not recognized.
  Propagation policies (ARCH-TX-006) stay undecided. Network calls inside transactions
  (ARCH-TX-005) need runtime tests.
- **No:** transaction placement stays a review concern.

**Q6. Should the shared Enforcer rules ban known obsolete dependencies (ARCH-DEP-002)?**

- **Yes (recommended):** `bannedDependencies`, including transitive ones, rejects:
  - `junit:junit` (JUnit 4; tests use JUnit Jupiter);
  - `log4j:log4j` (end of life, with known vulnerabilities);
  - `commons-logging:commons-logging` (replaced by Spring's own bridge; see the
    correction under User decision: not banned);
  - the Java EE `javax` APIs that Spring Boot 3 and later replaced with Jakarta EE
    (`javax.persistence`, `javax.servlet`, `javax.validation`, `javax.ws.rs`).

  An allowlist of approved libraries (ARCH-DEP-001) and BOM alignment (ARCH-DEP-003)
  stay undecided.
- **No:** obsolete dependencies are found by review or Trivy only.

### User decision

The user answered Yes to Q1–Q6, each time the recommended answer. No further rationale
was given. Annotations and types are matched by fully qualified name, as in the earlier
ArchUnit rules.

**Q1 and Q2, placement.** ArchUnit rule `ARCH-COMPONENT-PLACEMENT`, for classes of a
registered service:

| Component | Allowed in |
|---|---|
| `@Controller`, `@RestController` | `adapter.in.web` |
| `@Entity`, `@Embeddable`, `@MappedSuperclass`, and the persistence namespaces of DEC-005 Q1 | `adapter.out.persistence`, `bootstrap` |
| Methods or classes annotated `@KafkaListener`, `@KafkaHandler`, `@RabbitListener`, `@RabbitHandler`, `@JmsListener` | `adapter.in.messaging` |
| `KafkaTemplate`, `org.apache.kafka.clients.producer.Producer`, `RabbitTemplate`, `JmsTemplate`, `StreamBridge` | `adapter.out.messaging`, `bootstrap` |
| Implementations of `application.port.in` interfaces | `application.service` |
| Implementations of `application.port.out` interfaces | `adapter.out` |
| `@Configuration`, `@SpringBootApplication`, `@EnableWebSecurity`, `@EnableMethodSecurity`, classes with `@Bean` methods | `bootstrap` |

Persistence types in the core and in inbound adapters stay reported by
`ARCH-CORE-INDEPENDENCE` and `PATTERN-PERSISTENCE-ADAPTER`. The new rule adds the
outbound adapters other than `persistence`. Because the application class lives in
`bootstrap`, component scanning must name the service's base package, for example
`@SpringBootApplication(scanBasePackages = "com.example.orders")`.

**Q3, naming.** ArchUnit rule `ARCH-NAMING` checks the table in Q3. A Spring Data
repository interface is an interface that extends, directly or indirectly, an interface
in `org.springframework.data`. A class has message listener methods when a method or
the class carries one of the listener annotations above.

**Q4, wiring.** ArchUnit rule `ARCH-WIRING`, for adapters (the core already rejects
Spring types):

- no dependency on `ApplicationContext`, `ConfigurableApplicationContext`,
  `BeanFactory`, `ListableBeanFactory`, `AutowireCapableBeanFactory`,
  `ApplicationContextAware` or `BeanFactoryAware`;
- for all packages except `bootstrap`: no constructor call to a port implementation or
  a Spring stereotype class, other than the class itself or its nested classes.

`config.rego` fails `spring.main.allow-circular-references` set to `true`.

**Q5, transactions.** ArchUnit rule `ARCH-TRANSACTIONS`:

- in adapters other than `adapter.out.persistence`, no dependency on Spring, Jakarta or
  `javax` `@Transactional`, `TransactionTemplate`, `TransactionalOperator`,
  `PlatformTransactionManager`, `ReactiveTransactionManager` or `TransactionManager`;
- no call from a class to one of its own methods annotated `@Transactional`.

**Q6, banned dependencies.** `config/maven/enforcer-rules.xml` adds
`bannedDependencies`, searching transitive dependencies, for `junit:junit`,
`log4j:log4j`, `javax.persistence:*`, `javax.servlet:*`, `javax.validation:*` and
`javax.ws.rs:*`.

Correction found while implementing: `commons-logging:commons-logging` is not banned,
although Q6 listed it. Q6 assumed that Spring replaces Commons Logging with its own
bridge. That was true up to Spring Framework 6 (`spring-jcl`). Spring Framework 7, used
by Spring Boot 4, removed `spring-jcl`: `spring-core` 7.1.0 has a compile dependency on
`commons-logging:commons-logging:1.3.5` (checked on Maven Central, 2026-12-02). A
Spring Boot 4.2.0 service with the web, JPA, validation, actuator and test starters
resolves `commons-logging` 1.4.0, and its build fails when the ban includes it. Banning
it would fail every Spring Boot 4 service build, which Q6 did not intend. The other entries
are unchanged. The user was told of the correction in the handoff.

## Trade-offs

- The ArchUnit rules add no tool; they run in the existing evaluation and report. Each
  can reject a legitimate design, which then goes through the scoped exception
  workflow.
- Placement, naming and transaction rules turn documented conventions into gates, at
  the cost of moving code that does not follow them.
- Annotation matching by name keeps the verifier free of Spring, but misses
  application-defined meta-annotations.
- Banned dependencies can fail a build through a transitive dependency of a third-party
  library; an exclusion in the service pom fixes it.

## Anti-patterns

- Adopting every catalog rule regardless of the selected profile.
- Treating an annotation check as proof of runtime security or transaction behavior.
- Running a second tool for a rule an adopted check already enforces.
- Inventing a naming designation for a type no service uses yet.

## Verification

Each adopted rule needs passing and failing fixtures, a self-test and a CI job. The
architecture test registry maps each catalog rule to its check, or to why it is not
checked.

Evidence recorded on 2026-12-02, run locally (not yet on GitHub CI):

- `tools/archunit`: `ComponentRulesTest` (6 tests: placement, naming, wiring,
  transactions, self-invocation and a CLASS-retention MapStruct mapper) and the new
  `HexagonalRulesTest` cases rejecting cache and serialization libraries in the core
  pass through `./scripts/check-architecture.sh`. `python3 scripts/test-architecture.py`
  passes (8 tests).
- Conftest: `conftest verify` passes 53 tests, including rejecting and accepting
  `spring.main.allow-circular-references`. `python3 scripts/test-policies.py` passes.
- Maven Enforcer: `python3 scripts/test-maven-enforcer.py` passes. Directly declared
  `junit:junit` and `javax.servlet:javax.servlet-api` fail the build, and so does a
  transitive `log4j:log4j`. The same dependency with an exclusion passes, and so does
  `org.springframework:spring-core:7.1.0`.
- Q6 correction: a Spring Boot 4.2.0 project ran `validate` with the shared rules. It
  passed. With `commons-logging:commons-logging` banned, `BannedDependencies` failed
  on `commons-logging:jar:1.4.0`, which Spring Framework 7 needs. The ban therefore
  leaves `commons-logging` out.
- Registry: `python3 scripts/check-architecture-registry.py` reports 98 architecture
  tests: 74 enforced, 16 not yet applicable, 7 deferred and 1 manual.
  `python3 scripts/test-architecture-registry.py` passes.
- The principle, pattern, standards, documentation and SonarQube preparation
  self-tests pass. SonarQube server verification is unavailable.
