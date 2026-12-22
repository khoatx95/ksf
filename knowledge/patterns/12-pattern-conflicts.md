# 12. Pattern conflicts and compatibility decisions

## What

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e169c6c648191a01f215355607521).

This catalog records the source's 52 listed relationships, including its locking
and retry composition examples. Questions and scope details adapt those examples
to this repository. Some counterparts are requirements or operations, such as
strong consistency and payment processing, rather than cataloged patterns.

Compatibility depends on scope. Two approaches may be alternatives for one cache
write or workflow step and still coexist in different parts of a service. These
classifications are guidance from the conversation, not universal Spring Boot
rules, approved defaults, or executable validation.

### Relationship types

| Type | Meaning within the relevant scope | Decision handling |
|---|---|---|
| Mutually exclusive | Alternative policies for the same responsibility | Choose the policy or separate the scopes explicitly. |
| Conflicting | One approach can compromise another's objective | Establish the required guarantee and accepted trade-off. |
| Conditional | Composition depends on explicit constraints | Check the constraints and resolve missing choices. |
| Complementary | Different responsibilities contribute to one outcome | Consider when needed; no automatic adoption or decision request. |
| Redundant | Responsibilities overlap | Establish whether separate layers serve distinct requirements. |

## Why

Pattern names alone do not establish safe composition. The catalog exposes competing ownership, missing constraints, and duplicated responsibilities before they become implementation failures.

## Where

Evaluate interactions at the specific operation, cache key or resource, message flow, workflow step, or execution boundary. Store selected composition and constraints in [decision records](../decisions/README.md).

## When

Consult this catalog when selected patterns share a responsibility, interact through execution order, or require constraints that are not yet established. Reuse existing decisions within their scope; complementary combinations alone do not trigger a new decision.

## How

### When to ask for a decision

1. Identify the concrete operation, workflow step, resource, and environment.
   Read the related patterns, architecture standards, and
   [principle conflicts](../principles/12-principle-conflicts.md).
2. Check [existing decisions](../decisions/README.md) and the user's current
   instructions. Reuse an answer only within its scope and conditions.
3. When a choice remains unresolved, create a pending `DEC-NNN` record with the
   relevant `PAT-NNN` and any `PC-NNN` IDs. Describe requirements, evidence,
   alternatives, consequences, recommended option, and a focused question.
4. Ask the user before implementing the dependent choice. Complete independent
   investigation and preparation first; continue unrelated work while waiting.
5. Record the explicit answer, rationale if provided, scope, composition order,
   constraints, and verification needed. Preserve history if a later decision
   supersedes it. Silence and source recommendations do not count as decisions.

Only actual task decisions enter the decision index. The relationships below are
not a backlog of unanswered questions. A missing pair does not establish that a
combination is compatible; inspect its actual behavior.

Identify the affected relationship IDs, inspect actual composition and configuration, prepare concrete alternatives, and apply the recorded user decision within its scope.

## Trade-offs

Relationships distinguish incompatible choices, conditional compositions, complementary responsibilities, and overlap. The detailed entries retain their original scope checks and decision questions.

### Mutually exclusive within the same scope

Related: [caching](08-caching-patterns.md),
[persistence](04-data-persistence-patterns.md), and
[distributed transactions](05-distributed-transaction-patterns.md).

| ID | Patterns | Scope and tension | Decision to ask when relevant |
|---|---|---|---|
| PAT-001 | Write-Through / Write-Behind | One cache write's persistence policy | Must the backing store be updated before acknowledging this write, or may persistence be deferred? |
| PAT-002 | Hard Delete / Soft Delete | One record deletion operation | Should this operation remove the record or mark it deleted, and what retention or erasure requirements apply? |
| PAT-003 | Saga Choreography / Saga Orchestration | Authority for one workflow step | Does an orchestrator direct this step or do participants react to events, and who owns recovery? |
| PAT-004 | Cache-Aside / Read-Through | Ownership of one cache miss | Does application code or the cache integration load the missing value? |

These scope distinctions allow mixed policies across different operations. A
workflow using an orchestrator can still publish events; the decision concerns
who controls the step, not whether events exist.

### Conflicting objectives

Related: [persistence](04-data-persistence-patterns.md),
[distributed transactions](05-distributed-transaction-patterns.md),
[messaging](06-messaging-and-integration-patterns.md),
[resilience](07-resilience-patterns.md), and [caching](08-caching-patterns.md).

| ID | Patterns or requirements | Scope and tension | Decision to ask when relevant |
|---|---|---|---|
| PAT-005 | Optimistic Locking / Pessimistic Locking | Concurrent updates trade conflict retries against lock waiting | Which approach meets this operation's contention, correctness, and latency requirements? |
| PAT-006 | Write-Behind / Strong Consistency | Acknowledged writes may precede durable database updates | Is deferred persistence acceptable for this data, and what loss or visibility bounds are required? |
| PAT-007 | Stale-While-Revalidate / Strong Consistency | A read may return an old cached value | May this read serve stale data, and what freshness limit applies? |
| PAT-008 | Read Replica / Read-Your-Writes | A replica may lag a completed write | Which reads must observe the caller's write, and how should they be routed or synchronized? |
| PAT-009 | Database per Service / Cross-Service ACID Transaction | Independent stores complicate a shared commit boundary | Must these changes commit atomically, or can a distributed workflow satisfy the business invariant? |
| PAT-010 | Event Sourcing / Traditional CRUD as source of truth | Competing authoritative state for one business entity | Is the event history or current-state record authoritative, and which other representation is derived? |
| PAT-011 | Batch Processing / Low-Latency Processing | Waiting for a batch consumes the response budget | What batch size and maximum wait meet the latency and throughput targets? |
| PAT-012 | Retry / Fail Fast | Recovery attempts delay the final error | Which failures should be retried, with what attempt limit and deadline? |
| PAT-013 | Competing Consumers / Global Message Ordering | Parallel processing can finish messages out of order | Is order required globally or per key, and where is concurrent processing permitted? |
| PAT-014 | Sharding / Global Transactions | One operation spanning shards needs coordination | Must this transaction span shards, or can data placement and workflow boundaries keep it local? |
| PAT-015 | Soft Delete / Permanent Data Erasure | A deletion marker retains the underlying data | When must data be physically removed, and which copies or derived records are included? |

PAT-005 describes a strategy choice, not a blanket prohibition on using both lock
types for an entity. PAT-010 concerns authoritative writes; an event-sourced model
can still have current-state read projections.

### Conditional combinations

Related: [resilience](07-resilience-patterns.md),
[messaging](06-messaging-and-integration-patterns.md),
[distributed transactions](05-distributed-transaction-patterns.md),
[caching](08-caching-patterns.md),
[application design](02-application-design-patterns.md), and
[observability](10-security-and-observability-patterns.md).

| ID | Patterns or operations | Scope and condition | Decision to ask when relevant |
|---|---|---|---|
| PAT-016 | Retry / Circuit Breaker | Wrapper order changes which failures the breaker observes | Should the breaker measure each attempt or the overall retried call, and what retry and timeout budgets apply? |
| PAT-017 | Retry / Non-idempotent Operation | A repeated attempt may repeat a side effect | What deduplication or outcome-reconciliation mechanism makes a retry safe, or must retry be disabled? |
| PAT-018 | Retry / Rate Limiter | Attempts consume admission capacity according to wrapper order | Must each attempt acquire a permit, and what shared budget bounds retry traffic? |
| PAT-019 | Retry / Bulkhead | Backoff may retain scarce concurrency slots | Should a permit cover the whole retry sequence or only active attempts? |
| PAT-020 | Retry Topic / Message Ordering | Deferred failures can be overtaken | May later messages proceed, or must processing pause within the required ordering scope? |
| PAT-021 | Timeout / Retry | Per-attempt deadlines can exceed the overall deadline | What total deadline includes attempts, backoff, and cleanup? |
| PAT-022 | Transactional Outbox / Event Sourcing | Separate stores may duplicate event persistence | Does a distinct integration-event outbox serve a required contract, or can committed events supply the relay? |
| PAT-023 | Multi-Level Cache / Cache Invalidation | Local and shared caches can diverge | Which invalidation, versioning, or expiry policy bounds inconsistency at every level? |
| PAT-024 | Distributed Lock / Database Transaction | Lease lifetime and commit lifetime may differ | What prevents a lost or expired lock holder from committing conflicting work? |
| PAT-025 | Async Processing / JPA Unit of Work | Persistence context does not automatically cross execution boundaries | What data crosses the boundary, and where does the async task open and close its own unit of work? |
| PAT-026 | Distributed Tracing / Async Processing | Execution handoffs can lose trace context | Which context must be propagated and linked across threads or messages? |
| PAT-027 | Batch Processing / Idempotent Consumer | Partial success complicates replay and deduplication | Is progress committed per item or batch, and how are already completed effects recognized on replay? |
| PAT-028 | Fallback / Payment Processing | A substitute result may misrepresent the business outcome | Which pending, failed, or unavailable result is valid without falsely reporting payment success? |

#### Retry and circuit breaker composition

For PAT-016, these are alternative wrapper orders, not an approved default:

| Outermost to innermost | Breaker observation | Decision implication |
|---|---|---|
| Retry → Circuit Breaker → Dependency | Individual attempts | The breaker may open before the retry budget is exhausted; decide which failures remain retryable. |
| Circuit Breaker → Retry → Dependency | Overall retried call | Intermediate failures may be hidden; decide whether that matches the intended failure threshold. |

Record the chosen order together with the attempt limit, retryable failures,
backoff, overall deadline, and interaction with other limits. Verify the actual
wrapper configuration when implementing the decision.

### Complementary relationships

Related: [distributed transactions](05-distributed-transaction-patterns.md),
[resilience](07-resilience-patterns.md), [caching](08-caching-patterns.md),
[messaging](06-messaging-and-integration-patterns.md),
[application design](02-application-design-patterns.md),
[domain design](03-domain-driven-design-patterns.md), and
[observability](10-security-and-observability-patterns.md).

These entries record useful combinations from the source. Their scope checks are
not automatic requests for approval; ask only if a concrete choice is unresolved.

| ID | Patterns | Combined responsibility | Scope or configuration to establish |
|---|---|---|---|
| PAT-029 | Transactional Outbox / Idempotent Consumer | Durable publication plus duplicate-effect protection | Event identity, deduplication lifetime, and consumer commit boundary. |
| PAT-030 | Transactional Outbox / CDC | Relay committed outbox changes | Published schema, relay checkpoint, and replay behavior. |
| PAT-031 | Transactional Inbox / Idempotent Consumer | Persist incoming message identity and processing state | Atomicity between deduplication and business effects. |
| PAT-032 | Saga / Compensating Transaction | Recover from partially completed business workflows | Compensation ownership, retry behavior, and irreversible steps. |
| PAT-033 | CQRS / Event Sourcing | Build query projections from event history | Projection delay, replay rules, and event authority. |
| PAT-034 | Retry / Exponential Backoff | Space repeated recovery attempts | Attempt limit, delay cap, and overall deadline. |
| PAT-035 | Exponential Backoff / Jitter | Spread recovery attempts across callers | Delay distribution and maximum wait. |
| PAT-036 | Rate Limiter / Concurrency Limiter | Bound arrival rate and in-flight work | Separate rate and concurrency budgets and rejection behavior. |
| PAT-037 | Circuit Breaker / Bulkhead | Limit dependency failures and resource contention | Protected dependency, pool boundaries, and wrapper order. |
| PAT-038 | Cache-Aside / Singleflight | Collapse simultaneous loads for one key | Coordination scope, loader failure, and waiter deadline. |
| PAT-039 | Cache-Aside / TTL Jitter | Spread expiry-driven reloads | Expiry variation within the allowed freshness limit. |
| PAT-040 | Publish–Subscribe / Competing Consumers | Independent subscriptions with parallel workers | Consumer-group boundaries and ordering per key or partition. |
| PAT-041 | Dead Letter Queue / Retry Topic | Retry recoverable failures and isolate exhausted work | Retry limit, dead-letter routing, and replay ownership. |
| PAT-042 | Correlation ID / Distributed Tracing | Relate requests, messages, and telemetry | Identifier propagation and sensitive-data restrictions. |
| PAT-043 | Ports and Adapters / Dependency Injection | Supply infrastructure implementations at defined boundaries | Port ownership and dependency direction. |
| PAT-044 | Aggregate / Repository | Persist objects through a business consistency boundary | Aggregate boundaries and repository transaction behavior. |

### Potentially redundant combinations

Related: [persistence](04-data-persistence-patterns.md),
[application design](02-application-design-patterns.md),
[resilience](07-resilience-patterns.md), [caching](08-caching-patterns.md), and
[microservices](09-microservice-patterns.md).

| ID | Patterns | Overlap to inspect | Decision to ask when relevant |
|---|---|---|---|
| PAT-045 | Optimistic Locking / Atomic SQL Update | Concurrent modification protection | Does an atomic statement preserve the whole invariant, or is an additional version check needed? |
| PAT-046 | Distributed Lock / Pessimistic Locking | Exclusive access to a resource | Which resource does each lock protect, and does using both add a required guarantee? |
| PAT-047 | Repository / Additional generic DAO | Repeated data-access abstraction | Does the extra layer add a distinct contract or only delegate existing methods? |
| PAT-048 | Bulkhead / Concurrency Limiter | Limits on concurrent resource use | Do they protect different workloads or duplicate the same permit boundary? |
| PAT-049 | API Gateway Rate Limiter / Service Rate Limiter | Admission control at multiple layers | What platform and dependency budgets must each layer enforce? |
| PAT-050 | Application Retry / Infrastructure Retry | Nested recovery policies can multiply attempts | Which layer owns retries, or what combined attempt budget makes both necessary? |
| PAT-051 | Cache-Aside / Custom Read-Through Layer | Repeated ownership of cache loading | Which layer owns the load, and can the other delegate without another policy? |
| PAT-052 | Service Discovery / Kubernetes Service Discovery | Multiple instance-location mechanisms | Which discovery mechanism is authoritative for each deployment environment? |

Redundancy can be intentional. For example, PAT-049 can protect a platform-wide
budget at the gateway and a database budget inside the service. Record those
distinct scopes before concluding that a layer should be removed.

### Illustrative compatibility matrix

The source also illustrates messaging and resilience combinations with this
matrix. It is a review aid; the scoped records and implementation evidence take
precedence over this simplified view. `C` means complementary, `?` conditional,
`I` no interaction shown in this example, and `—` the same pattern. `I` is not a
verified compatibility guarantee.

| Pattern | Outbox | Inbox | Idempotency | Retry | Circuit Breaker | Rate Limiter | Concurrency Limiter | Strict Ordering |
|---|---|---|---|---|---|---|---|---|
| Outbox | — | C | C | C | I | I | I | ? |
| Inbox | C | — | C | C | I | I | I | ? |
| Idempotency | C | C | — | C | I | I | I | I |
| Retry | C | C | C | — | ? | ? | ? | ? |
| Circuit Breaker | I | I | I | ? | — | C | C | I |
| Rate Limiter | I | I | I | ? | C | — | C | I |
| Concurrency Limiter | I | I | I | ? | C | C | — | ? |
| Strict Ordering | ? | ? | I | ? | I | I | ? | — |

## Anti-patterns

Combining patterns by name alone, assuming a complementary pair is mandatory, interpreting a matrix cell as proof, and resolving wrapper order or recovery semantics silently.

## Verification

### Recording and validating outcomes

Use the [decision template](../decisions/README.md#decision-record-template).
One decision may reference multiple pattern relationships and principle conflicts;
different scopes may require different decisions for the same pair. Keep stable
IDs and record review triggers when guarantees or deployment conditions change.

The source proposes future machine-readable rules and a compatibility validator.
[DEC-005](../decisions/DEC-005-pattern-enforcement.md) adopted one. The
[pattern registry](13-pattern-verification.md) keeps a copy of every relationship below,
and its validator fails when the copy and this catalog disagree. Each service declares
its patterns. When two declared patterns have a relationship that is not complementary,
the service must cite a decided record whose `pattern-decision` block names the service
and the relationship. No pair is rejected outright. Relationships with a requirement or
operation on one side, such as Strong Consistency, cannot be detected from declarations
and stay review items.

| Review outcome | Action for a concrete task |
|---|---|
| Compatible | Proceed within established requirements and decisions. |
| Recommended | Consider complementary patterns when they serve a requirement. |
| Conditional | Establish and verify constraints; ask for unresolved choices. |
| Incompatible in this scope | Hold the dependent implementation until the user resolves the choice or scope. |

No implementation decision or factory-wide priority is approved by adding this
catalog. Verification of a chosen combination belongs with the implementation,
including relevant duplicate-delivery, timeout, ordering, partial-failure, and
recovery behavior.

Verify the actual composition against its recorded scope and constraints; preserve stable `PAT` IDs and links to related principles and decisions.
