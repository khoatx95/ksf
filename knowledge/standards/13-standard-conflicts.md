# 13. Standards conflicts and compatibility decisions

## What

Source: [Spring Boot Standards — conflict discussion](https://chatgpt.com/s/t_6b0e27ab48fc8191b42acf60775e1a2a).

This catalog records the source's 60 tabulated pairings and its additional
SonarQube / SpotBugs overlap example, using stable `STC-NNN` IDs. The source's
pairings and concerns are preserved; relationship labels, scoped questions, and
configuration checks adapt them for this repository. These are potential
interactions, not 61 pending decisions or automatic incompatibility rules.

Compatibility depends on the operation, schema, message contract, module,
service profile, and environment. Different policies can coexist at different
scopes. Tool examples do not select a vendor, and recommendations do not override
existing standards or user decisions.

### Relationship types

| Type | Meaning in the affected scope | Example or handling |
|---|---|---|
| CONFLICTS_WITH | Requirements cannot both be satisfied under the stated configuration | Competing migration owners for one schema (STC-002). |
| ALTERNATIVE_TO | Different ways to meet the same requirement | Pagination contracts (STC-003); select a contract for the endpoint. |
| CONSTRAINED_BY | One requirement must fit another's limits | Retry budget within the operation deadline (STC-009). |
| REQUIRES | A requirement depends on another | OpenID Connect requires OAuth 2.0 (STC-047). |
| COMPLEMENTS | Requirements address related responsibilities | Rate and concurrency limits (STC-054). |
| SUPERSEDES | A specification replaces an earlier one | RFC 9457 supersedes RFC 7807 (STC-006); evaluate affected contracts. |
| OVERLAPS_WITH | Checks cover some of the same responsibilities | SonarQube and SpotBugs (STC-061). |

Directions in row labels refer to the displayed A and B columns. Labels describe
this source scenario; establish the actual scope and configuration before using
them to block or approve work. Complementary relationships can also have a
required dependency, as in STC-047.

## Why

Individually reasonable requirements can conflict when applied to the same operation or configured with incompatible budgets. The catalog makes those interactions explicit before enforcement or implementation.

## Where

Evaluate standards at the service profile, module, schema, API or event contract, operation, and deployment environment where they apply.

### Scope and authority notes

- STC-006 concerns the authoritative specification. RFC 9457 obsoletes RFC 7807;
  that fact does not imply every existing payload requires a breaking change.
  Evaluate the contract and migration scope. See the
  [RFC Editor's RFC 9457 publication](https://www.rfc-editor.org/rfc/rfc9457).
- STC-007 does not reopen the repository's selected
  [Hexagonal Architecture](../architecture/01-code-architecture.md). Reuse that
  selection unless a concrete task needs an explicit exception or change.
- STC-028 concerns the existing
  [service data ownership standard](../architecture/02-application-architecture.md).
  Access through the owner's published contracts remains the current approach.
- Some delivery, acknowledgment, and migration policies are incompatible in the
  same scope even though the source groups them under conditional conflicts.
  Separating operations or phases can change which relationship applies.

## When

Consult this catalog when applicable requirements compete within the same scope, depend on incompatible configuration, or require a version or exception decision. Existing standards and scoped decisions continue to apply.

## How

### When to ask for a decision

1. Identify applicable standards and their versions, requirement levels,
   service profile, configuration, and concrete scope. Read the relevant
   [principle conflicts](../principles/12-principle-conflicts.md),
   [pattern compatibility](../patterns/12-pattern-conflicts.md), and current
   architecture standards where they affect the choice.
2. Reuse [recorded decisions](../decisions/README.md) and explicit user
   instructions within their scope. Do not ask again for a settled choice.
3. If a relevant choice is unresolved, prepare a pending `DEC-NNN` record with
   the `STC-NNN` IDs and any related `PC-NNN` or `PAT-NNN` IDs. Include evidence,
   applicable requirements, concrete options, consequences, a recommendation,
   and a focused question. Investigate enough to make the options reviewable.
4. Ask the user before implementing that choice. Continue independent work.
   Do not silently weaken a required guarantee, select a competing standard, or
   treat unanswered questions as approval.
5. Record the explicit answer, scope, rationale if supplied, constraints, and
   verification. For exceptions, include the affected requirement, authority,
   conditions, and expiry or review trigger. Preserve superseded decisions.

The questions below are prompts for actual tasks. Complementary pairs need no
approval unless an unresolved configuration or policy choice affects the task.
Missing pairs are not proof of compatibility. This catalog is documentation,
not an installed compatibility validator or evidence of compliance.

### Proposed machine-readable rules

The following examples are preserved from the source for future tooling design.
Their `MUST` levels, tool selections, and identifiers are illustrative, not new
approved requirements. Executable rules would need to link to the stable `STC`
relationships, applicable profiles, verified constraints, and user decisions.

```yaml
id: DB-MIGRATION-001
name: Flyway schema migration
level: MUST

scope: database-schema

relationships:
  conflicts_with:
    - DB-MIGRATION-LIQUIBASE
    - DB-HIBERNATE-AUTO-UPDATE

  complements:
    - DB-MIGRATION-VALIDATION
```

```yaml
id: RELIABILITY-RETRY-001
name: Retry policy
level: MUST

scope: outbound-operation

relationships:
  constrained_by:
    - RELIABILITY-TIMEOUT
    - RELIABILITY-RATE-LIMIT

constraints:
  - rule: retry_budget <= operation_deadline

  - rule: operation_is_safe_to_retry
```

```yaml
id: API-ERROR-9457
name: HTTP Problem Details
level: MUST

scope: rest-api

relationships:
  supersedes:
    - API-ERROR-7807

  complements:
    - API-OPENAPI
    - SEC-INFORMATION-DISCLOSURE
```

## Trade-offs

The following groups preserve the source concerns, relationship types, and decision questions. The proposed priority hierarchy remains a proposal rather than a default resolution.

### Scoped alternatives and incompatible conventions

Related: [coding](01-coding-standards.md), [architecture](02-architecture-standards.md), [API](03-api-standards.md), [database](05-database-standards.md), and [messaging](06-messaging-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-001 | Google Java Style | Another incompatible Java style | ALTERNATIVE_TO | Conflicting formatting rules | Which formatter and configuration version govern this Java module? |
| STC-002 | Flyway migrations | Liquibase migrations | CONFLICTS_WITH | Competing ownership of schema migration | Which migration tool owns this schema, and how will any existing migration history be transferred? Decided for every service by [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 Q1: Flyway. |
| STC-003 | Offset pagination | Cursor pagination | ALTERNATIVE_TO | Different pagination contracts for the same operation | Which pagination contract should this endpoint expose, and how will existing clients migrate? |
| STC-004 | URI-based API versioning | Header-based API versioning | ALTERNATIVE_TO | Competing version resolution conventions | Which input resolves this API's version, and what happens if URI and header disagree? |
| STC-005 | Snake_case JSON properties | CamelCase JSON properties | CONFLICTS_WITH | Conflicting serialization conventions | Which property naming convention governs this payload, and are aliases needed during migration? |
| STC-006 | RFC 7807 as authoritative specification | RFC 9457 as authoritative specification | SUPERSEDES (B → A) | RFC 9457 supersedes RFC 7807 | Which API contracts still reference RFC 7807, and what migration is needed to reference RFC 9457? |
| STC-007 | Layered dependency rules | Strict Hexagonal dependency rules | CONFLICTS_WITH | Potentially conflicting dependency directions | Which dependency rules apply to this module under the existing Hexagonal Architecture standard? |
| STC-008 | Avro serialization | Protobuf serialization | ALTERNATIVE_TO | Different encoding formats for the same message contract | Which encoding and schema version define this message contract? |
| STC-062 | Maven build | Gradle build | ALTERNATIVE_TO | Different build tools, dependency rules and wrappers for the same Java service | Which build tool governs Java services? Decided for all services by [DEC-003](../decisions/DEC-003-architecture-fitness-functions.md): Maven with the shared Enforcer rules. |
| STC-063 | Google Java Style naming (Checkstyle `AbbreviationAsWordInName`, no consecutive capitals) | Integration test classes named `*IT` ([DEC-004](../decisions/DEC-004-standards-enforcement.md) Q2, [DEC-007](../decisions/DEC-007-integration-tests.md)) | CONFLICTS_WITH | Every `*IT` class name has two consecutive capitals, so the style check fails on every integration test | Which rule governs test class names, and how narrowly is the other one exempted? Decided for all services by [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K10: `*IT` stays; one scoped Checkstyle suppression. |

### Reliability constraints

Related: [reliability](09-reliability-standards.md), [configuration](10-configuration-standards.md), and [deployment](11-build-and-deployment-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-009 | Retry | Timeout | CONSTRAINED_BY (A by B) | Retries exceed the total timeout budget | What total deadline includes every attempt, backoff, and cleanup, and which retry budget fits it? |
| STC-010 | Retry | Rate limiting | CONSTRAINED_BY (A by B) | Retries increase request throughput | Does each retry consume a permit, and what combined request-rate budget applies? |
| STC-011 | Retry | Circuit breaker | CONSTRAINED_BY (A by B) | Retry attempts interact poorly with circuit states | Should the breaker observe individual attempts or the overall retried call, and in what wrapper order? |
| STC-012 | Retry | Idempotency | CONSTRAINED_BY (A by B) | Retrying non-idempotent operations creates duplicates | Which operations are safe to retry, and what deduplication or reconciliation prevents duplicate effects? |
| STC-013 | Retry | Message ordering | CONSTRAINED_BY (A by B) | Retried messages may be processed out of order | Within which key or workflow must a retry preserve processing order? |
| STC-014 | Concurrency limiting | Availability targets | CONSTRAINED_BY (A by B) | Restricting concurrency can increase rejection rates | What concurrency limit and rejection or queuing behavior meet the service's availability target? |
| STC-015 | Graceful shutdown | Deployment termination deadline | CONSTRAINED_BY (A by B) | Insufficient time to complete in-flight requests | What drain time fits the platform termination deadline, and how is unfinished work recovered? |
| STC-016 | Backpressure | Latency targets | CONSTRAINED_BY (A by B) | Queuing increases latency | What queue bound and maximum wait meet the latency target before work is rejected? |
| STC-064 | RPO and RTO | Backup and recovery policies | CONSTRAINED_BY (A by B) | The recovery point cannot be newer than the last backup, and the recovery time includes restoring it | What data loss and downtime may each service accept, and which backup frequency and method (a dump at delivery, scheduled dumps, WAL archiving) meets them? |

### Security constraints

Related: [security](04-security-standards.md), [API](03-api-standards.md), and [documentation](12-documentation-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-017 | Stateless JWT authentication | Immediate token revocation | CONSTRAINED_BY (A by B) | Revocation requires additional state or checks | How quickly must tokens be revoked, and what state or validation checks are acceptable to meet that requirement? |
| STC-018 | Audit logging | Sensitive data protection | CONSTRAINED_BY (A by B) | Audit logs may expose confidential information | Which audit fields are necessary, and what redaction and access controls protect them? |
| STC-019 | Data retention | Right to erasure | CONSTRAINED_BY (A by B) | Retention requirements may conflict with deletion obligations | Which confirmed retention and erasure obligations apply to these records, and how must conflicting scopes be resolved? |
| STC-020 | Detailed error responses | Information disclosure prevention | CONSTRAINED_BY (A by B) | Error details may expose internal information | Which error details can be exposed to this caller without disclosing protected internal information? |
| STC-021 | Public API documentation | Internal API confidentiality | CONSTRAINED_BY (A by B) | Documentation may expose private endpoints | Which interfaces may appear in public documentation, and how is private documentation access controlled? |
| STC-022 | Strict access control | Operational accessibility | CONSTRAINED_BY (B by A) | Operators require controlled emergency access | What scoped emergency-access process, expiry, and audit evidence are required for operators? |

### Database constraints

Related: [database](05-database-standards.md) and [architecture](02-architecture-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-023 | Strict normalization | Denormalized read models | CONSTRAINED_BY (B by A) | Different data modeling requirements | Which model is authoritative, and may a separate read projection be denormalized? |
| STC-024 | Strong consistency | Eventual consistency | CONFLICTS_WITH | Different guarantees for the same operation | What consistency guarantee applies to this operation, and what delay is acceptable elsewhere? |
| STC-025 | Extensive indexing | High write throughput | CONSTRAINED_BY (A by B) | Index maintenance increases write overhead | Which indexes meet measured read requirements within the write budget? |
| STC-026 | Physical deletion | Mandatory historical retention | CONFLICTS_WITH | Data must be deleted and retained | Which records must be retained or erased, for which periods and applicable requirements? |
| STC-027 | Long-running transactions | Low lock contention | CONSTRAINED_BY (A by B) | Transactions holding locks can block concurrent operations | Which transaction boundary meets atomicity needs without exceeding acceptable lock duration? |
| STC-028 | Strict service data ownership | Cross-service direct database access | CONFLICTS_WITH | Violates ownership boundaries | Can the integration use the owner's API or events, or is an explicit exception to the existing ownership standard needed? |
| STC-029 | Automatic Hibernate schema updates | Migration-only schema management | CONFLICTS_WITH | Competing schema modification mechanisms | Which mechanism alone may change this schema, and should Hibernate be limited to validation? Decided for all services by [DEC-004](../decisions/DEC-004-standards-enforcement.md): only migrations; Hibernate and JPA may at most validate. |

### Messaging constraints

Related: [messaging](06-messaging-standards.md) and [reliability](09-reliability-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-030 | At-most-once delivery | At-least-once delivery | ALTERNATIVE_TO | Different delivery guarantees | What delivery guarantee applies to this channel, including the accepted loss or duplicate behavior? |
| STC-031 | Strict message ordering | Unrestricted parallel processing | CONFLICTS_WITH | Processing order may change | What ordering scope permits parallel work without violating the required sequence? |
| STC-032 | Strict message ordering | Retry topics | CONSTRAINED_BY (B by A) | Failed messages may be overtaken | May later messages proceed while a failed message waits on a retry topic? |
| STC-033 | Strict message ordering | Dead-letter and continue | CONSTRAINED_BY (B by A) | Later messages proceed before failed messages | Should a failed message block its ordering scope or enter a dead-letter queue while later work continues? |
| STC-034 | Schema backward compatibility | Unrestricted schema modifications | CONFLICTS_WITH | Breaking changes violate compatibility | Which compatibility rules govern this schema version, and how must breaking changes be introduced? |
| STC-035 | Unlimited retries | Bounded processing duration | CONFLICTS_WITH | Messages may never complete | What attempt or time bound ends processing, and what recovery path handles exhausted messages? |
| STC-036 | Immediate acknowledgment | Guaranteed processing before acknowledgment | CONFLICTS_WITH | Conflicting acknowledgment boundaries | At what durable processing milestone may this message be acknowledged? |

### Observability constraints

Related: [observability](07-observability-standards.md) and [security](04-security-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-037 | Full request logging | Data masking | CONSTRAINED_BY (A by B) | Sensitive request fields may be exposed | Which request fields may be logged, and where must masking occur before persistence? |
| STC-038 | 100% trace sampling | Low telemetry overhead | CONSTRAINED_BY (A by B) | Increased resource consumption | Which sampling policy provides required evidence within the telemetry budget? |
| STC-039 | Unlimited metric dimensions | Bounded metric cardinality | CONFLICTS_WITH | Excessive time-series generation | Which labels and cardinality limits answer operational questions without unbounded series growth? |
| STC-040 | Synchronous logging | Low request latency | CONSTRAINED_BY (A by B) | Logging may block request processing | Which logs require synchronous persistence, and what buffering or loss behavior is acceptable elsewhere? |
| STC-041 | Long log retention | Limited storage budget | CONSTRAINED_BY (A by B) | Storage requirements increase | What retention periods and storage tiers satisfy evidence requirements within the storage budget? |

### Testing and deployment constraints

Related: [testing](08-testing-standards.md), [configuration](10-configuration-standards.md), and [deployment](11-build-and-deployment-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-042 | Run every test on every commit | Fast CI feedback | CONSTRAINED_BY (A by B) | Excessive pipeline duration | Which tests must run on each commit, and which may run at another stage within the accepted risk and feedback target? |
| STC-043 | Immutable deployment artifacts | Environment-specific artifact builds | CONFLICTS_WITH | Different artifacts across environments | How should environment-specific configuration be injected while promoting the same built artifact? |
| STC-044 | Automatic production deployment | Mandatory manual approval | CONFLICTS_WITH | Conflicting deployment authorization | Which production changes require a human release decision, and what automation is authorized after it? |
| STC-045 | Zero-downtime deployment | Breaking database migrations | CONSTRAINED_BY (B by A) | Old and new application versions become incompatible | What expand-and-contract migration plan allows old and new application versions to coexist? |
| STC-046 | Automatic rollback | Irreversible database migrations | CONSTRAINED_BY (A by B) | Previous application versions may no longer work | Which recovery path remains valid after the schema change: rollback, restore, or forward repair? |

### Complementary relationships

Related: [standards groups](README.md#standards-groups).

These checks describe how complementary standards work together; they are not automatic decision requests.

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-047 | OAuth 2.0 | OpenID Connect | COMPLEMENTS; REQUIRES (B → A) | Authorization and authentication | Establish the authorization flow and identity requirements; OpenID Connect depends on OAuth 2.0. |
| STC-048 | OAuth 2.0 | JWT | COMPLEMENTS | Authorization framework and token format | Specify token format separately from the authorization flow; using OAuth does not require every token to be a JWT. |
| STC-049 | RBAC | ABAC | COMPLEMENTS | Role-based and attribute-based access control | Define how role and attribute rules combine, including precedence when their decisions differ. |
| STC-050 | OpenAPI | AsyncAPI | COMPLEMENTS | Synchronous and asynchronous contracts | Assign contracts to HTTP and message interfaces, with shared model ownership where needed. |
| STC-051 | AsyncAPI | CloudEvents | COMPLEMENTS | Contract description and event envelope | Identify which document describes the channel contract and which fields form the event envelope. |
| STC-052 | CloudEvents | Avro / Protobuf | COMPLEMENTS | Event metadata and serialization | Define event metadata, content type, and payload encoding separately. |
| STC-053 | OpenTelemetry | W3C Trace Context | COMPLEMENTS | Telemetry and trace propagation | Set instrumentation and trace propagation behavior across relevant boundaries. |
| STC-054 | Rate limiting | Concurrency limiting | COMPLEMENTS | Throughput and simultaneous execution protection | Define separate rate and in-flight budgets and their combined rejection behavior. |
| STC-055 | Unit testing | Integration testing | COMPLEMENTS | Different testing scopes | Assign isolated and integrated verification responsibilities without treating one as a replacement for the other. Applied by [DEC-007](../decisions/DEC-007-integration-tests.md): Surefire runs `*Test`, Failsafe runs `*IT`. |
| STC-056 | Checkstyle | SonarQube | COMPLEMENTS | Coding conventions and code quality | Distinguish formatting or convention checks from broader quality findings and remove duplicate reporting where useful. |
| STC-057 | SemVer | Conventional Commits | COMPLEMENTS | Versioning and commit conventions | Define how commit categories inform releases; do not infer a version change without the chosen release policy. Conventional Commits adopted for new commits by [DEC-004](../decisions/DEC-004-standards-enforcement.md); no release policy yet. Release policy decided by [DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 Q3: per-service SemVer from commit types. |
| STC-058 | GitOps | Infrastructure as Code | COMPLEMENTS | Deployment and infrastructure management | Identify which repository and controller own infrastructure and deployment state. |
| STC-059 | OWASP Top 10 | OWASP ASVS | COMPLEMENTS | Risk awareness and security verification | Use risk categories to guide attention and explicit verification requirements to assess controls. Applied by [DEC-008](../decisions/DEC-008-security-quality-gates.md): the Top 10 guides the static security rules; an ASVS level stays undecided (`STD-SEC-01`). |
| STC-060 | SPDX | CycloneDX | COMPLEMENTS | Alternative or parallel SBOM representations | Select the representation required by each consumer and keep parallel SBOMs tied to the same artifact. |

### Overlapping verification tools

Related: [coding standards](01-coding-standards.md).

| ID | Standard A | Standard B | Relationship | Source concern or benefit | Decision question or scope check |
|---|---|---|---|---|---|
| STC-061 | SonarQube | SpotBugs | OVERLAPS_WITH | Some code-quality and defect checks cover the same ground. | Which checks provide distinct evidence, and how should duplicate findings be reported or suppressed? SpotBugs, and so FindSecBugs, is not adopted ([DEC-001](../decisions/DEC-001-principle-verification-tooling.md), [DEC-004](../decisions/DEC-004-standards-enforcement.md), [DEC-008](../decisions/DEC-008-security-quality-gates.md)). |

### Proposed conflict priorities

The source suggests the following hierarchy. It has not been approved as a
factory-wide policy and does not resolve individual conflicts automatically.

| Proposed priority | Requirement category |
|---|---|
| 1 | Applicable legal and regulatory requirements |
| 2 | Mandatory security and compliance requirements |
| 3 | Business correctness and data integrity |
| 4 | Contractual requirements and service commitments |
| 5 | Reliability and availability requirements |
| 6 | Architecture and maintainability requirements |
| 7 | Performance and resource optimization |
| 8 | Developer preferences and formatting |

Determine the actual source and scope of each requirement. For example, a latency
target can be contractual rather than an optional optimization. Record the user's
scoped resolution instead of inferring a winner from this table.

## Anti-patterns

Treating different scopes as universally incompatible, letting two tools own one schema without a transition decision, applying a proposed priority as automatic approval, and choosing configuration values independently of their combined constraints.

## Verification

### Retry budget example

For STC-009, the source gives an operation deadline of 3 seconds, with three
attempts lasting up to 2 seconds each and two 500 ms backoffs:

`3 × 2 s + 2 × 0.5 s = 7 s`, before any additional overhead.

The configured maximum exceeds the operation deadline. Ask for the applicable
attempt and wait budgets; do not silently raise the deadline or remove required
recovery behavior. Record whether the deadline includes cancellation and cleanup.

### Compatibility review and verification

```mermaid
flowchart TD
    requirements["Project requirements"] --> selection["Selected architecture and patterns"]
    selection --> standards["Applicable standards, versions, and scopes"]
    standards --> checks["Check alternatives, dependencies, constraints, and configuration"]
    checks --> unresolved{"Unresolved choice?"}
    unresolved -->|Yes| prepare["Prepare decision record and ask the user"]
    prepare --> answer["Record explicit answer and conditions"]
    answer --> checks
    unresolved -->|No| implement["Implement within established requirements"]
    implement --> verify["Verify applicable requirements"]
```

This is the intended review workflow, not an implemented generator or validator.
No unresolved dependent implementation proceeds while waiting for an answer;
independent work can continue.

The source proposes separate catalogs for requirements, compatibility,
constraints, and exceptions. This repository currently stores requirements in
[standards groups](README.md), compatibility in this file, and task-specific
constraints and exceptions in [decision records](../decisions/README.md).
Approved mandatory requirements should have corresponding verification evidence.
Preserve `STC` IDs as the catalog grows, and link replacement decisions when scope
or requirements change.
