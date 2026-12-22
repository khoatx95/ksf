# Architectural responsibility verification

The shared ArchUnit suite checks compiled production Java against the
[hexagonal source structure](../../knowledge/architecture/01-code-architecture.md).
ArchUnit **1.5.1**, JUnit **5.13.4**, and Maven plugins are pinned in the
[verification module](../../tools/archunit/pom.xml). The module is repository
tooling; it does not select Maven as the build system for applications.

## Run

Prerequisites: JDK 21, Maven 3.9+, Python 3.9+, Bash, and any tools required by the
applications' build commands. Initial dependency resolution needs Maven Central.

```sh
./scripts/check-architecture.sh
```

The runner discovers Java applications in `services/`, validates their
configuration, runs their build commands, and imports the declared production
class directories together. Architecture violations, invalid configuration,
compilation failures, missing outputs, duplicate class names, and empty imports
fail the command. Surefire text/XML reports are written to
`tools/archunit/target/surefire-reports/`.

The [centralized SonarQube runner](../sonarqube/README.md) sets
`ARCHUNIT_REPORT_FILE` to export structured XML from the same rule evaluation.
The report is deleted before each run and produced only after input/source coverage
validation. Findings are written before the architecture assertion fails, so they
can be published without turning a failed check into success. Class-to-source
mapping comes from parsed declarations; unmapped generated violations remain
explicit and block centralized publication.

Before building, the runner deletes existing `.class` files in the configured
production outputs. A successful no-op build cannot reuse those stale artifacts.
It then passes a manifest of discovered production sources to the verifier. The
JDK parser reads each compilation unit and requires all declared top-level types
and annotated package descriptors to be present in the imported bytecode. This
handles records, interfaces, and multiple top-level types whose names differ
from the source filename. Missing declarations fail even when the output
directory contains other valid classes. Source packages must also belong to
their configured service.

With no applications, the runner still executes the shared rule regression tests
and explicitly reports that application verification was skipped. Passing those
fixtures is not evidence about an application that does not exist yet.

## Application configuration

Every Java application must have `services/<application-name>/architecture.json`:

```json
{
  "basePackage": "com.example.ingestion",
  "buildCommand": ["./mvnw", "--batch-mode", "clean", "compile"],
  "classDirectories": ["target/classes"],
  "communication": ["request-response", "event-driven"],
  "data": ["crud"],
  "patterns": ["application/data-mapper"]
}
```

This is a template to adapt, not an additional application. Java services build with
the Maven wrapper, so the build command starts with `./mvnw`
([DEC-003](../../knowledge/decisions/DEC-003-architecture-fitness-functions.md); Gradle
needs a new decision). The build passes the `validate` phase, so it also runs the shared
[Maven Enforcer rules](../maven/README.md). Commands run as argument arrays from the
application directory without shell expansion. `communication` and `data` declare the
service's architecture, and `patterns` the patterns it adopts
([DEC-005](../../knowledge/decisions/DEC-005-pattern-enforcement.md)). This runner ignores them;
[check-policies](../conftest/README.md) validates them against
[architecture.schema.json](../schemas/architecture.schema.json) and the service's
adapters and contracts. Do not put this runner inside that build command: that would
recursively launch verification.

The build command must clean and compile **all production Java modules**, including
generated production sources; it must fail on compilation errors. List every
module's production output directory, for example `core/target/classes` and
`adapters/target/classes`. Paths are relative to the application and must stay
inside it. Do not include test output or dependency JARs. Source discovery uses
`**/src/main/java/**/*.java`, excluding `target`, `build`, and `.git`; extend the
runner before adopting other source layouts. A configured generated-only
application is also checked.

Coverage reconciliation applies to discovered `src/main/java` sources. Generated
bytecode in every configured output is checked, but custom generated-source roots
are not included in the source manifest. Extend source discovery before relying
on source coverage for those roots. The build remains responsible for compiling
the actual current sources; this is not artifact provenance verification.

Each service needs a unique, non-overlapping base package. All imported classes
must belong to one registered service and a documented responsibility package.
Every configured service and class directory must contain production classes;
optional architectural layers may be absent. Unregistered Java applications fail
instead of silently disappearing from verification. Invoke the repository runner
from the application's normal verification workflow after its behavior tests;
keep the manifest build command limited to compilation to avoid recursion.

## Enforced boundaries

Each violation message starts with its rule ID, which the
[architecture registry](../architecture/registry.json) maps to its constraint.

| Rule ID | Check | What fails |
|---|---|---|
| `ARCH-SOURCE-STRUCTURE` | Source responsibilities | Classes outside `domain`, `application.model`, `application.port.in/out`, `application.service`, `adapter.in/out`, or `bootstrap` |
| `ARCH-DEPENDENCY-DIRECTION` | Dependency direction | Dependencies that violate the canonical package dependency table, including core-to-adapter and inbound-adapter-to-service-implementation dependencies |
| `ARCH-BOOTSTRAP-ISOLATION` | Bootstrap isolation | Dependencies on bootstrap from other packages |
| `ARCH-PORT-INTERFACES` | Port contracts | Concrete classes in port packages (technical types in port signatures fail `ARCH-CORE-INDEPENDENCE`) |
| `ARCH-CORE-INDEPENDENCE` | Core independence | Dependencies from domain/application code to the namespaces in [forbidden-core-packages.txt](forbidden-core-packages.txt), including annotations and generic types |
| `ARCH-CORE-IO` | Infrastructure I/O | Core dependencies on concrete JDK file/network I/O types, plus filesystem/network operations on `File`, `Path`, and `URL` |
| `ARCH-ADAPTER-SEPARATION` | Adapter separation | Direct dependencies between inbound/outbound adapters or distinct adapter groups such as `adapter.in.web` and `adapter.in.messaging` |
| `ARCH-SERVICE-ISOLATION` | Service isolation | Dependencies on another registered service's implementation packages |
| `ARCH-NO-PACKAGE-CYCLES` | Package cycles ([PackageCycles](../../tools/archunit/src/test/java/com/kbi/factory/architecture/PackageCycles.java), DEC-003) | A dependency cycle between packages of one service; reported on every class with an edge inside the cycle |

The first package below `adapter.in` or `adapter.out` identifies an adapter group;
its deeper packages are its implementation details. Domain objects and application
models remain available where the canonical dependency table permits them. Wiring
in bootstrap may depend on both core and adapters.

The I/O checks preserve value types such as `Path` and `URI`, pure path operations,
and in-memory streams. Actual filesystem access, file streams, sockets, and
network/file channels belong in adapters. The concrete types and operation lists
are maintained in `HexagonalRules`; new infrastructure APIs still require review.

Checks analyze bytecode dependencies, not runtime reflection or configuration
strings. They do not establish business correctness, transaction behavior,
data ownership in SQL, or the absence of business logic in bootstrap. The known
technical namespace list is deliberately visible and must be extended when
adopting new frameworks/SDKs; it cannot classify every external library. Required
external type names are checked even when dependency JARs are not imported, but
this suite does not inspect those libraries' implementation or transitive behavior.
Review dependencies and service contracts alongside the automated results.

Keep generated API client models outside another registered service's internal
base package. Any exception must follow the existing
[decision workflow](../../knowledge/decisions/README.md); do not weaken a rule or
omit classes merely to get a passing result.

## Code implementation principles

[PrincipleRules](../../tools/archunit/src/test/java/com/kbi/factory/architecture/PrincipleRules.java)
runs in the same evaluation as the hexagonal rules. It shares the report and the
failure, and SonarQube receives both. Each violation message starts with a rule ID
that the [principle registry](../principles/registry.json) maps to its principle.
Annotations are matched by name, so the verifier needs no Spring or Jakarta
dependency.

| Rule ID | Principle | Rejects |
|---|---|---|
| `CODE-EXPLICIT-DEPENDENCIES` | Explicit Dependencies | Field or method injection (`@Autowired`, `@Value`, `@Inject`, `@Resource`); inject through the constructor |
| `CODE-ENCAPSULATION` | Encapsulation, Immutability | Public non-final fields |
| `CODE-CONSISTENT-ERROR-HANDLING` | Consistent Error Handling | `@ExceptionHandler` outside a `@RestControllerAdvice`/`@ControllerAdvice`, and advice outside `adapter.in` |
| `CODE-BOUNDED-QUERIES` | Bounded Queries | A Spring Data repository method returning `List`, `Collection`, `Set`, `Iterable` or `Stream` without a `Pageable`, `Limit` or `ScrollPosition` parameter or a `First`/`Top` name, and calls to `findAll` without one ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q11) |
| `CODE-NO-PROFILES` | Externalized Configuration | `@Profile` on production classes or members; environments differ only in configuration (DEC-013 K11 Q13c) |
| `CODE-STATELESS` | Statelessness | Any dependency on `HttpSession` or Spring's session-scope annotations (`@SessionScope`, `@SessionAttributes`, `@SessionAttribute`); state lives in the database ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K30 Q2) |
| `CODE-COMPOSITION` | Composition over Inheritance | A class extending another class of its own service, unless both are exceptions; framework and JDK base classes are allowed (DEC-013 K30 Q3) |

`PrincipleRulesTest` covers a passing and a failing fixture for each rule. It uses
stand-in annotations with the real names.

## Engineering patterns

[PatternRules](../../tools/archunit/src/test/java/com/kbi/factory/architecture/PatternRules.java)
runs in the same evaluation and report. It checks the structural part of the patterns
adopted in [DEC-005](../../knowledge/decisions/DEC-005-pattern-enforcement.md). The
[pattern registry](../patterns/registry.json) maps each rule ID to its patterns.

| Rule ID | Patterns | Rejects |
|---|---|---|
| `PATTERN-PERSISTENCE-ADAPTER` | Repository, Service Layer, Data Transfer Object | Inbound adapter dependencies on JPA, Hibernate ORM (not Hibernate Validator), JDBC, `org.springframework.orm`, or Spring Data repository and store modules. `org.springframework.data.domain` (`Pageable`, `Sort`) stays allowed. The core already rejects these through `ARCH-CORE-INDEPENDENCE` |
| `PATTERN-PORT-IMPLEMENTATIONS` | Adapter, Ports and Adapters, Service Layer, Application Service | An `application.port.in` interface without a concrete implementing class in `application.service` of the same service, or an `application.port.out` interface without one in `adapter.out`. A lambda in `bootstrap` does not count |
| `PATTERN-STATELESS-SINGLETON` | Singleton | A non-static, non-final field in a class annotated `@Component`, `@Service`, `@Repository`, `@Controller`, `@RestController`, `@ControllerAdvice`, `@RestControllerAdvice` or `@Configuration`, unless it is also annotated `@Scope`, `@RequestScope`, `@SessionScope` or `@ConfigurationProperties` |
| `PATTERN-LOCK-TIMEOUT` | Pessimistic Locking | A method with `@Lock(PESSIMISTIC_*)` without a `jakarta.persistence.lock.timeout` query hint in `@QueryHints` (DEC-013 K11 Q14) |

Annotations are matched by name. A stereotype that an application defines through its
own meta-annotation is not recognized. `PatternRulesTest` covers passing and failing
fixtures for each rule.

## Spring component rules

[ComponentRules](../../tools/archunit/src/test/java/com/kbi/factory/architecture/ComponentRules.java)
runs in the same evaluation and report. It checks the rules adopted in
[DEC-006](../../knowledge/decisions/DEC-006-architecture-tests.md) from the
[architecture test catalog](../../knowledge/architecture/06-architecture-tests.md). The
[architecture test registry](../architecture/tests.json) maps each rule ID to the catalog
IDs it covers.

| Rule ID | Catalog IDs | Rejects |
|---|---|---|
| `ARCH-COMPONENT-PLACEMENT` | ARCH-PKG-001, 002, 004–007, ARCH-EVT-001, 002, ARCH-DB-005, 007, ARCH-DI-004, ARCH-SEC-003 | Controllers outside `adapter.in.web`; message listeners outside `adapter.in.messaging`; message producers outside `adapter.out.messaging` and `bootstrap`; persistence types in an outbound adapter other than `adapter.out.persistence`; Spring configuration (`@Configuration`, `@SpringBootApplication`, `@EnableWebSecurity`, `@EnableMethodSecurity`, `@Bean` methods) outside `bootstrap`; inbound port implementations outside `application.service` and outbound port implementations outside `adapter.out` |
| `ARCH-NAMING` | ARCH-NAME-001–005, 007, 008 | Controllers not named `*Controller`, inbound ports not `*UseCase`, Spring Data repositories not `*Repository`, JPA entities not `*Entity`, classes with listener methods not `*Consumer`, `@Configuration` classes not `*Config` (except the `@SpringBootApplication` class), MapStruct mappers not `*Mapper` |
| `ARCH-WIRING` | ARCH-DI-005, 006 | `ApplicationContext`, `BeanFactory` and the `*Aware` interfaces in adapters; a constructor call to a port implementation or a Spring stereotype class outside `bootstrap` (a class may construct itself and its nested classes) |
| `ARCH-SECURITY-COMPONENTS` | ARCH-SEC-004, 005, 007 ([security gates](../../knowledge/standards/16-security-gates.md) ARCH-SEC-03 to 06, 08) | JWT libraries (`org.springframework.security.oauth2.jwt`, Nimbus, JJWT) outside `bootstrap` and `adapter.in.web`; cryptography (`javax.crypto`, Spring Security `crypto.encrypt`, Bouncy Castle) outside `adapter.out`; Spring Security password encoder implementations outside `bootstrap` (the `PasswordEncoder` interface is allowed); `System.getenv` and `System.getProperty` outside `bootstrap`; `SecurityContextHolder` and `SecurityContext.setAuthentication` changes outside `bootstrap` and `adapter.in` ([DEC-008](../../knowledge/decisions/DEC-008-security-quality-gates.md) Q5) |
| `ARCH-NO-CATCH-ALL` | ARCH-MOD-005 | A package named `common`, `shared`, `util`, `utils`, `helper`, `helpers` or `misc` anywhere below a service's base package: catch-all packages hide ownership, and without shared modules none can depend on business modules ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K33 Q2) |
| `ARCH-TRANSACTIONS` | ARCH-TX-001, 003, 004, 006 | `@Transactional` (Spring, Jakarta, `javax`), `TransactionTemplate`, `TransactionalOperator` and transaction managers in adapters other than `adapter.out.persistence`; a call from a class to its own `@Transactional` method; a propagation other than the default `REQUIRED` (`@Transactional(propagation = ...)`, Jakarta `TxType`, `setPropagationBehavior`) in production code ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q5) |

The core already rejects every Spring, persistence and transport type
(`ARCH-CORE-INDEPENDENCE`), so these rules check adapters and `bootstrap`, and a
violation in the core is reported once. `ARCH-SECURITY-COMPONENTS` also checks the core
for the non-Spring libraries and calls it names. Annotations and types are matched by name;
application-defined meta-annotations are not recognized.

Because the `@SpringBootApplication` class lives in `bootstrap`, component scanning must
name the service's base package, for example
`@SpringBootApplication(scanBasePackages = "com.example.orders")`, or `bootstrap` must
define the beans itself.

## Verify changes to the verifier

```sh
python3 scripts/test-architecture.py
./scripts/check-architecture.sh
```

Java regression tests compile temporary fixtures and check a valid hexagon,
forbidden dependencies, port signatures, framework annotations, adapter
separation, service boundaries, and invalid import scopes. Runner tests exercise
real compilation, a passing application, an intentionally failing application,
missing configuration/output, partial compilation, stale output reuse, failed
builds, and paths containing spaces. Java tests also exercise file/network I/O,
method references, permitted value types, and source-to-bytecode coverage.

GitHub Actions runs both commands on pull requests and pushes to `main` and uploads the
reports; the `pre-commit` hook runs them locally (DEC-009). Its JDK 21 runner must be extended when an application needs another
toolchain or build prerequisite. Intentional failing fixtures are confined to
temporary directories; no sample application is added to `services/`.

PMD's [structural checks](../pmd/README.md) remain complementary: PMD flags class
size/complexity signals, while ArchUnit checks the architectural dependencies
above. See the official [ArchUnit user guide](https://www.archunit.org/userguide/html/000_Index.html)
for bytecode imports and rule semantics.
