# 12. Principle conflicts and decisions

## What

This catalog records potential tensions between the engineering principles in
this directory. Use it to identify decisions needed for a concrete task; the
presence of a pair does not mean the principles always conflict.

Source: [Spring Boot Principles — shared conversation](https://chatgpt.com/s/t_6b0e143a9e2c81919c67f5db40f689b0).
The 60 pairs below follow the conversation's eight groups. The decision questions
adapt those pairs to this repository. Names such as throughput, explicit
configuration, and developer productivity include competing objectives and
practices, even when they are not standalone entries in the principle documents.

## Why

Principles can pull an implementation in different directions. Recording the tension makes the relevant choice visible instead of letting an implicit priority decide it.

## Where

Apply each entry at the affected component, service boundary, data operation, or delivery workflow. Record actual outcomes in [knowledge/decisions](../decisions/README.md).

## When

Consult the relevant group when requirements make two principles compete. Reuse existing scoped decisions; do not open a decision for every potential pair.

## How

### How to use this catalog

- Check applicability: identify the service, operation, business invariants, and
  measurable requirements that make the trade-off relevant.
- Check the current architecture standards and existing
  [decision records](../decisions/README.md). A scoped decision does not establish
  a factory-wide rule.
- For an unresolved choice, record concrete alternatives and their consequences,
  then ask the user the relevant question before implementing that choice.
- Record the answer and its scope. Leave unanswered choices pending while
  continuing independent work. Do not interpret source recommendations as user
  approval or as permission to relax mandatory requirements.

The catalog is not a list of 60 pending implementation decisions. A decision
record is created when a task encounters a relevant conflict. No global priority
hierarchy or automatic winner is established by this document.

### Recording outcomes

Use the [decision record template](../decisions/README.md#decision-record-template)
for actual choices. Several conflict IDs may share one record when they concern
the same choice. Separate records are needed when the scope or requirements differ.

Preserve these IDs as the catalog grows. Link new records from the decision index;
an approved outcome applies only to its stated scope and conditions.

## Trade-offs

The groups below preserve the competing objectives and the question needed to resolve each actual trade-off. No listed pair establishes an automatic winner.

### Fundamental engineering

Related: [fundamentals](01-fundamental-engineering-principles.md),
[architecture](02-architecture-principles.md),
[code implementation](03-code-implementation-principles.md).

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-001 | DRY / Loose Coupling | Should these domains share an owned abstraction, or retain duplication so they can evolve independently? |
| PC-002 | DRY / KISS | Is the repeated business knowledge stable enough to justify the proposed abstraction? |
| PC-003 | YAGNI / Extensibility (OCP) | Which confirmed extension needs justify adding extension points now? |
| PC-004 | KISS / Dependency Inversion | Which boundaries need replaceable implementations, and where is a direct dependency acceptable? |
| PC-005 | KISS / Domain-Driven Design | Does this capability need a rich domain model, or would a simpler model meet its rules? |
| PC-006 | Fail Fast / Graceful Degradation | Which failures must stop the operation, and which permit an explicitly limited result? |
| PC-007 | Convention over Configuration / Explicit Configuration | Which implicit defaults are acceptable, and which settings must be visible and explicit? |
| PC-008 | Immutability / Performance | Does measured allocation cost justify scoped mutation, and how will invariants remain protected? |

### Architecture

Related: [architecture principles](02-architecture-principles.md),
[factory principles](11-software-factory-principles.md), and the existing
[code](../architecture/01-code-architecture.md) and
[application](../architecture/02-application-architecture.md) architecture standards.

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-009 | Independent Deployability / Shared Components | What shared-library upgrade coordination is acceptable for these independently deployed services? |
| PC-010 | Data Ownership / Strong Consistency | Must this invariant hold across services immediately, or can the workflow tolerate delayed reconciliation? |
| PC-011 | Statelessness / Performance | Is local cached state acceptable, and what freshness, failover, and replica behavior must it preserve? |
| PC-012 | Framework Independence / Convention over Configuration | Which layers may depend on Spring, and where must framework details stay behind adapters? |
| PC-013 | API First / Evolutionary Architecture | Which contract is committed now, and how will consumers migrate when it changes? |
| PC-014 | Standardization / Evolutionary Architecture | Does this measured requirement warrant a scoped exception to the current standard? |
| PC-015 | Service Isolation / Minimize Network Calls | Should this interaction preserve the service boundary, batch calls, or prompt a boundary redesign? |
| PC-016 | Separation of Concerns / KISS | Which layers provide necessary separation here, and does simplifying them require an architecture exception? |

### Data engineering

Related: [data principles](04-data-engineering-principles.md) and
[data architecture](../architecture/04-data-architecture.md).

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-017 | Data Integrity / Write Performance | Which integrity guarantees are required, and which design meets them within the write budget? |
| PC-018 | Strong Consistency / Availability | During a network partition, should this operation reject or delay requests to retain strong consistency, or allow a weaker guarantee? |
| PC-019 | Atomicity / Short Transactions | Which changes must commit together, and which work can move outside that transaction? |
| PC-020 | Concurrency Safety / Throughput | Which locking or atomic-update strategy meets the invariant under the expected contention? |
| PC-021 | Query Efficiency / Write Efficiency | Which read targets justify each index's measured write and storage cost? |
| PC-022 | Auditability / Storage Efficiency | Which audit evidence must be retained, for how long, and in which storage tier? |
| PC-023 | Backward Compatibility / Schema Simplicity | How long must both schema versions coexist, and what allows the old version to be removed? |
| PC-024 | Data Retention / Data Minimization | What minimum records and retention periods satisfy the applicable business and privacy requirements? |

### Distributed systems

Related: [distributed systems principles](05-distributed-systems-principles.md) and
[communication architecture](../architecture/03-communication-architecture.md).

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-025 | Strong Consistency / Eventual Consistency | Which reads require immediately committed state, and what delay is acceptable elsewhere? |
| PC-026 | Ordering Awareness / Parallel Processing | Must ordering hold per entity, partition, or workflow, and where may processing run concurrently? |
| PC-027 | Controlled Retry / Fail Fast | Which failures merit retries, and what total deadline ends the attempt? |
| PC-028 | Controlled Retry / Backpressure | What retry budget, admission limit, and overload behavior keep recovery traffic within capacity? |
| PC-029 | Reliable Event Publishing / Low Latency | At what durability milestone may success be returned within the operation's latency target? |
| PC-030 | Failure Isolation / End-to-End Atomicity | Does the workflow require one atomic boundary, or are compensation and partial completion acceptable? |
| PC-031 | Graceful Degradation / Data Consistency | Which operations may use stale or partial results, and how will that limitation be exposed? |
| PC-032 | Bulkhead Isolation / Resource Efficiency | Which workloads need reserved capacity despite the cost of idle resources? |

### Performance and scalability

Related: [performance principles](06-performance-and-scalability-principles.md),
[data principles](04-data-engineering-principles.md), and
[distributed systems principles](05-distributed-systems-principles.md).

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-033 | Low Latency / High Throughput | What batch size and wait limit meet both response-time and throughput targets? |
| PC-034 | Bounded Resource Usage / Maximum Resource Utilization | What headroom and saturation thresholds should govern resource limits? |
| PC-035 | Cache Strategically / Data Consistency | Which data may be cached, with what staleness bound and invalidation behavior? |
| PC-036 | Horizontal Scalability / Resource Efficiency | What minimum replicas and scaling limits meet availability targets within the cost budget? |
| PC-037 | Load Shedding / Request Success Rate | Which requests may be rejected first, and what response or retry contract should callers receive? |
| PC-038 | Asynchronous Processing / Immediate Consistency | May the caller receive acceptance before completion, and how will it observe the final outcome? |
| PC-039 | Connection Pooling / Downstream Protection | What aggregate connection budget can all replicas consume without exhausting the dependency? |
| PC-040 | Controlled Retry / Tail Latency Awareness | How much of the end-to-end latency budget may retries consume? |

### Security

Related: [security principles](07-security-principles.md),
[observability principles](09-observability-principles.md), and
[data principles](04-data-engineering-principles.md).

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-041 | Defense in Depth / KISS | Which independent controls address the identified threats, and which add no required protection? Decided for the security gates of all services by [DEC-008](../decisions/DEC-008-security-quality-gates.md): static rules, executed tests and dependency scans as independent layers; no further scanners. |
| PC-042 | Least Privilege / Developer Productivity | Which scoped permissions and access process support the workflow within its security requirements? |
| PC-043 | Zero Trust / Low Latency | Which verification design meets both the trust-boundary requirements and latency budget? |
| PC-044 | Data Confidentiality / Observability | Which redacted fields and controlled diagnostic access are sufficient to investigate failures? |
| PC-045 | Tenant Isolation / Resource Efficiency | Which tenant boundaries require dedicated resources, and where is shared capacity acceptable? |
| PC-046 | Security Auditability / Sensitive Data Protection | Which audit fields prove the action without retaining unnecessary sensitive content? |
| PC-047 | Secure by Default / Backward Compatibility | How should affected consumers migrate when the required security fix changes existing behavior? |
| PC-063 | Brute-Force Resistance / Account Availability | After how many failures, for how long and how visibly does an account lock, given that anyone who knows the identifier can trigger the lock? |
| PC-064 | Session Security / Usability | How long may an authenticated session last, by inactivity and in total, before credentials must be presented again? |
| PC-065 | Account Enumeration Resistance / Actionable Feedback | Which account states may a response reveal, and to whom, so that legitimate people can recover without letting others probe accounts? |

### Testing and delivery

Related: [testing](08-testing-principles.md),
[delivery](10-devops-and-delivery-principles.md), and
[factory principles](11-software-factory-principles.md).

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-048 | Production-like Testing / Fast Feedback | Which checks require real dependencies, and at which pipeline stage should they run? Decided for integration tests of all services by [DEC-007](../decisions/DEC-007-integration-tests.md): Testcontainers in pull-request CI. |
| PC-049 | Comprehensive Testing / Rapid Delivery | Which failure risks must be verified before this release, and what residual risk is acceptable? |
| PC-050 | Test Isolation / End-to-End Validation | Which interactions need integrated verification beyond isolated tests? Decided for integration tests of all services by [DEC-007](../decisions/DEC-007-integration-tests.md): real internal components, external systems stubbed at the boundary. |
| PC-051 | Quality Gates / Deployment Frequency | Which checks must block deployment, and which may run later without violating release requirements? Decided for integration tests of all services by [DEC-007](../decisions/DEC-007-integration-tests.md): missing, skipped and failing required rule tests block the merge. Decided for security gates by [DEC-008](../decisions/DEC-008-security-quality-gates.md): fixable CRITICAL and HIGH vulnerabilities, forbidden licenses, failing security rules and expired waivers block the merge. |
| PC-052 | Independent Deployability / End-to-End Testing | Which compatibility evidence allows a service to release independently of the full system test cycle? |
| PC-053 | Standardization / Developer Autonomy | Which choices are fixed factory standards, and where may this team choose its own implementation? |
| PC-054 | Automation First / KISS | Does the expected frequency and error risk justify building and maintaining this automation? |
| PC-055 | Immutable Infrastructure / Emergency Recovery | Is a time-limited emergency exception needed, and how will the change return to versioned deployment? |

### Observability

Related: [observability](09-observability-principles.md),
[security](07-security-principles.md), and
[performance principles](06-performance-and-scalability-principles.md).

| ID | Competing principles or objectives | Decision to ask when relevant |
|---|---|---|
| PC-056 | Comprehensive Logging / Performance | Which events and log levels provide diagnostic value within the processing and I/O budget? |
| PC-057 | Distributed Tracing / Resource Efficiency | What trace sampling and retention preserve necessary evidence within the telemetry budget? |
| PC-058 | Detailed Metrics / Scalability | Which labels and cardinality limits answer operational questions without unbounded metric growth? |
| PC-059 | Auditability / Data Minimization | Which historical evidence is necessary, and when must identifying data be removed? |
| PC-060 | Observable by Design / KISS | What minimum instrumentation supports the service's operational decisions and SLOs? |
| PC-061 | Account Enumeration Resistance / Low Latency | Must responses take the same time whatever the account's state, and which work may leave the request path to achieve that? |
| PC-062 | Reproducible Builds / Timely Security Patching | How do pinned dependencies and base images get security fixes without giving up reproducible builds? Deferred by [DEC-015](../decisions/DEC-015-base-image-updates.md): digests are updated by hand for now. |

## Anti-patterns

Applying every principle maximally, treating source recommendations as approval, weakening a required guarantee without a decision, and reusing a local exception outside its scope.

## Verification

Confirm the referenced principles and requirements apply to the task. Check that any dependent implementation has an explicit scoped decision and that its required guarantees have corresponding evidence. Preserve all `PC` IDs and update links when adding records.
