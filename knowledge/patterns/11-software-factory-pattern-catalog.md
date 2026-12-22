# 11. Pattern catalog for your Software Factory

## What

The software factory pattern catalog organizes reusable solutions and proposes adoption levels and a shared documentation format.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

A common catalog makes candidate solutions findable and reduces repeated design work while retaining the context needed to choose them.

## Where

### Catalog groups

- [01. Object-oriented design patterns](01-object-oriented-design-patterns.md)
- [02. Application design patterns](02-application-design-patterns.md)
- [03. Domain-Driven Design patterns](03-domain-driven-design-patterns.md)
- [04. Data persistence patterns](04-data-persistence-patterns.md)
- [05. Distributed transaction patterns](05-distributed-transaction-patterns.md)
- [06. Messaging and integration patterns](06-messaging-and-integration-patterns.md)
- [07. Resilience patterns](07-resilience-patterns.md)
- [08. Caching patterns](08-caching-patterns.md)
- [09. Microservice patterns](09-microservice-patterns.md)
- [10. Security and observability patterns](10-security-and-observability-patterns.md)

Related: [pattern conflicts and compatibility decisions](12-pattern-conflicts.md) and
[pattern verification](13-pattern-verification.md).

### Proposed repository structure

This is the source conversation's proposed structure. This repository currently
keeps the requested group documents directly under `knowledge/patterns/`.

```text
software-factory/
├── principles/
├── architectures/
├── patterns/
│   ├── object-oriented/
│   ├── application/
│   ├── domain-driven-design/
│   ├── persistence/
│   ├── distributed-transaction/
│   ├── messaging/
│   ├── resilience/
│   ├── caching/
│   ├── microservices/
│   ├── security/
│   └── observability/
├── standards/
├── reference-implementations/
├── reusable-libraries/
├── service-templates/
├── testing/
└── quality-gates/
```

## When

These adoption levels are proposals from the shared conversation, not approved
factory-wide defaults or official Spring Boot standards. Select patterns according
to requirements and record relevant trade-offs through the existing
[principle conflict workflow](../principles/12-principle-conflicts.md) and
[pattern compatibility decisions](12-pattern-conflicts.md).

### Proposed adoption levels

| Level | Applicability | Patterns |
|---|---|---|
| 1 — Foundation | Proposed defaults for typical backend services | Dependency Injection, Repository, Service Layer, DTO, Data Mapper, Strategy, Structured Logging, Health Check, Timeout |
| 2 — Production capabilities | When functional or operational requirements justify them | Idempotency, Cache-Aside, Retry, Circuit Breaker, Bulkhead, Rate Limiter, Outbox, Inbox, DLQ, Optimistic Locking, Distributed Tracing |
| 3 — Advanced capabilities | When system complexity or scale requires them | Saga, CQRS, Event Sourcing, Sharding, CDC, Multi-Level Cache, Leader Election, Strangler Fig |

## How

### Suggested pattern documentation

The source proposes the following structure, illustrated with Transactional Outbox:

```yaml
name: Transactional Outbox
category: distributed-transaction

problem:
  Database update and message publication
  may fail independently.

solution:
  Persist business data and outbox event
  within the same database transaction.

applicability:
  - Reliable event publication
  - Event-driven microservices

tradeoffs:
  - Eventual consistency
  - Additional database writes
  - Possible duplicate delivery

implementation:
  framework: Spring Boot
  database: PostgreSQL
  messaging: Kafka

related_patterns:
  - Idempotent Consumer
  - Transactional Inbox
  - Change Data Capture

testing:
  - Transaction rollback
  - Duplicate publication
  - Relay failure
  - Concurrent processing
```

## Trade-offs

Shared definitions and reusable implementations reduce repeated work; a large catalog can encourage unnecessary patterns or force a generic solution onto a local requirement. Adoption levels guide consideration rather than mandate a pattern.

## Anti-patterns

Implementing all catalog entries in every service, turning proposed adoption levels into global requirements, and publishing a pattern without its applicability, costs, or verification.

## Verification

Check each entry against a demonstrated recurring problem, its declared scope, and relevant [pattern compatibility](12-pattern-conflicts.md). Verify examples or reference implementations with behavior and failure cases appropriate to the pattern; keep source and catalog links valid.
