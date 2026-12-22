# Engineering standards

## What

This catalog records the 12 groups in the shared conversation. It includes
external specifications, engineering frameworks, and internal conventions.
Specific versions, thresholds, tools, applicability, and exceptions must be
established for the affected service profile; listing an item does not adopt it
as a factory-wide requirement. Existing repository architecture standards remain
in effect.

### Engineering concepts

| Concept | Purpose | Examples |
|---|---|---|
| Principle | Guides a choice | SOLID, DRY, KISS |
| Architecture | Organizes a system | Hexagonal architecture, microservices |
| Pattern | Addresses a recurring problem | Outbox, Saga, Repository |
| Standard | Defines a requirement for an applicable scope | API contracts, error formats, naming conventions |

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

Standards make applicable expectations explicit and verifiable across projects, avoiding inconsistent conventions and undocumented enforcement choices.

## Where

### Standards groups

- [01. Coding standards](01-coding-standards.md)
- [02. Architecture standards](02-architecture-standards.md)
- [03. API standards](03-api-standards.md)
- [04. Security standards](04-security-standards.md)
- [05. Database standards](05-database-standards.md)
- [06. Messaging standards](06-messaging-standards.md)
- [07. Observability standards](07-observability-standards.md)
- [08. Testing standards](08-testing-standards.md)
- [09. Reliability standards](09-reliability-standards.md)
- [10. Configuration standards](10-configuration-standards.md)
- [11. Build and deployment standards](11-build-and-deployment-standards.md)
- [12. Documentation standards](12-documentation-standards.md)
- [14. Standards verification](14-standards-verification.md): how each standard is
  verified, or why it is not yet
- [15. Integration tests](15-integration-tests.md): the integration test rule catalog,
  selected by service capability and gated on executed evidence
- [16. Security quality gates](16-security-gates.md): the security gates and checklist
  rules, with their static checks, thresholds and executed evidence

Related: [standards conflicts and decisions](13-standard-conflicts.md),
[principle conflicts](../principles/12-principle-conflicts.md),
[pattern compatibility](../patterns/12-pattern-conflicts.md), and
[decision records](../decisions/README.md).

### Proposed standards architecture

```mermaid
flowchart TD
    principles["Engineering principles"] --> standards["Engineering standards"]
    standards --> architecture["Architecture catalog"]
    standards --> patterns["Pattern catalog"]
    architecture --> templates["Project templates"]
    patterns --> templates
    templates --> generation["Code generation"]
    generation --> gates["Automated quality gates"]
```

Architecture and pattern catalogs supply candidate solutions; applicable
standards constrain their selection. This diagram describes the source's proposed
factory workflow, not implemented generation or enforcement tooling.

## When

### Authority and applicability

The source proposes these categories; they are an organizational taxonomy rather
than a universal classification of specifications.

| Category | Role | Source examples |
|---|---|---|
| Formal standards and specifications | External technical requirements | RFC 9110, RFC 9457, OAuth 2.0, JWT, W3C Trace Context, OCI |
| Industry standards and frameworks | Commonly adopted engineering guidance | OpenAPI, AsyncAPI, OWASP ASVS, OpenTelemetry, SemVer, CloudEvents |
| Organizational standards | Requirements selected for the factory | Naming, package layout, pagination, testing, retries, logging, deployment |

A specification for describing APIs does not choose an organization's URL
prefix. Record local conventions separately from externally defined behavior.

### Proposed enforcement levels and applicability

The source proposes these levels. Their examples illustrate classification, not new approvals for every service.

| Level | Meaning | Example |
|---|---|---|
| MUST | Mandatory requirement | No hardcoded secrets |
| SHOULD | Recommended default | Constructor injection |
| MAY | Optional or context-dependent | Cursor pagination |

This terminology follows the approach of RFC 2119 and RFC 8174.

You should also classify standards by applicability.

| Standard | Applicability |
|---|---|
| Java coding style | All Java services |
| OpenAPI | HTTP API services |
| AsyncAPI | Message-driven services |
| Database migrations | Services with relational databases |
| Distributed tracing | Distributed systems |
| JWT validation | Services receiving JWTs |
| Idempotency | Operations requiring duplicate protection |
| Architecture boundaries | Selected architecture |
| Container standards | Containerized applications |

This prevents the Software Factory from applying unnecessary requirements to every project.

## How

### Proposed standards repository and rule format

The following layout and YAML are examples from the source. The requested
standards groups are stored directly under `knowledge/standards/` in this
repository. `MUST` inside the example does not approve a new global policy.

```text
engineering-standards/
├── coding/
│   ├── java-style.yaml
│   └── naming.yaml
├── architecture/
│   ├── dependency-rules.yaml
│   └── module-boundaries.yaml
├── api/
│   ├── rest.yaml
│   ├── error-response.yaml
│   └── pagination.yaml
├── security/
├── database/
├── messaging/
├── observability/
├── testing/
├── reliability/
├── configuration/
├── deployment/
├── documentation/
└── profiles/
    ├── base.yaml
    ├── rest-service.yaml
    ├── event-driven-service.yaml
    └── database-service.yaml
```

Each standard should be machine-readable wherever possible.

For example, `error-response.yaml`:

```yaml
id: API-001
name: Standard API error response
version: 1.0.0

level: MUST

applies-to:
  - rest-service

reference:
  - RFC-9457

requirements:
  - Use application/problem+json
  - Do not expose stack traces
  - Do not expose sensitive information

implementation:
  framework: spring-boot
  component: ProblemDetail

enforcement:
  - type: integration-test
  - type: openapi-validation
```

### Decisions and exceptions

Before implementing an unresolved standards choice, use the
[conflict workflow](13-standard-conflicts.md#when-to-ask-for-a-decision). Record
the scope, applicable specification version, selected requirement level, evidence,
and user answer. For an exception, record the affected requirement, rationale,
conditions, and review or expiry trigger. Every adopted mandatory requirement
should identify a verification mechanism; this catalog does not install those
tools or claim compliance.

## Trade-offs

Common requirements improve consistency and verification; they also impose configuration, migration, tooling, and exception-management costs. Use [standards conflicts](13-standard-conflicts.md) to resolve relevant choices within their actual scope.

## Anti-patterns

Treating all listed specifications and tools as mandatory, confusing internal conventions with externally required behavior, copying an illustrative `MUST` into policy without a decision, and claiming compliance from documentation alone.

## Verification

### Proposed verification mechanisms

| Standard category | Enforcement mechanism |
|---|---|
| Coding | Checkstyle, Spotless |
| Architecture | ArchUnit |
| API | Spectral, contract tests |
| Security | SAST, dependency scanning |
| Database | Migration validation |
| Messaging | Schema compatibility checks |
| Observability | Integration tests |
| Testing | JUnit, JaCoCo |
| Reliability | Load tests, fault injection |
| Deployment | OPA, Kyverno, CI/CD |
| Documentation | Documentation linting |

**The most important principle for a Software Factory is that every mandatory standard should have a corresponding verification mechanism**, automated where feasible.

The source proposes these 12 categories as an organizational taxonomy, not a universal Spring Boot specification. Specific requirements, thresholds, technology choices and exceptions should be defined separately for each service profile.

Check that each adopted requirement has a defined scope, version where applicable, verification mechanism, and evidence or a recorded exception.
The [standards verification registry](14-standards-verification.md) records, for each
standard, the checks adopted in
[DEC-004](../decisions/DEC-004-standards-enforcement.md) and earlier decisions, or why
the standard is not yet verified. `python3 scripts/check-standards-registry.py` fails
when a standard has no entry.
