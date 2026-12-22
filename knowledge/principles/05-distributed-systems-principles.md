# 5. Distributed systems principles

## What

Distributed systems principles define behavior when remote components fail, delay, or repeat work.

## Why

They address partial failures, duplicate effects, overload propagation, and inconsistent cross-service state.

## Where

Apply them to service calls, message producers and consumers, shared infrastructure, and distributed workflows.

## When

Use them when an operation crosses a process boundary or depends on asynchronous work.

Especially important for Spring Boot microservices using Kafka, Redis and external APIs.

## How

| Principle | Implementation |
|---|---|
| Assume Partial Failure | Any remote dependency can fail independently |
| Assume Duplicate Delivery | Idempotent message consumers |
| Eventual Consistency | Accept temporary inconsistency where appropriate |
| Reliable Event Publishing | Transactional Outbox |
| Distributed Transaction Management | Saga and compensating transactions |
| Ordering Awareness | Kafka partition key strategy |
| Timeout Everywhere | Explicit network and operation timeouts |
| Controlled Retry | Bounded retries with exponential backoff and jitter |
| Circuit Breaker | Prevent cascading dependency failures |
| Bulkhead Isolation | Separate resource pools for workloads |
| Backpressure | Limit incoming work to processing capacity |
| Graceful Degradation | Preserve essential functionality during failures |
| Failure Isolation | Limit the blast radius of failures |

## Trade-offs

Retries, isolation, and durable delivery improve resilience; they add latency, state, resource overhead, and recovery complexity.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#distributed-systems).

## Anti-patterns

Assuming exactly one delivery, retrying without a bound or safe side-effect contract, and treating a failed call as proof that no work occurred.

## Verification

Exercise timeouts, duplicate delivery, dependency outages, overload, and recovery; verify that business invariants and configured budgets still hold.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
