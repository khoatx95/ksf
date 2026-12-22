# 5. Distributed transaction patterns

## What

Patterns for maintaining consistency across multiple services and resources.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address the gap between committing local state and completing work in other services or message systems.

## Where

Apply them at service transaction boundaries, outbox or inbox stores, event histories, relays, and workflow coordinators.

## When

Use them when business consistency or reliable publication spans resources that can fail independently.

## How

| Pattern | Purpose |
|---|---|
| Saga Choreography | Coordinate transactions through events |
| Saga Orchestration | Coordinate transactions through a central orchestrator |
| Transactional Outbox | Reliably publish events associated with database transactions |
| Transactional Inbox | Reliably record and process incoming messages |
| Two-Phase Commit (2PC) | Coordinate atomic distributed transactions |
| Compensating Transaction | Semantically reverse previous business operations |
| Idempotent Consumer | Prevent duplicate processing effects |
| Event Sourcing | Store state changes as an event sequence |
| Change Data Capture (CDC) | Capture committed database changes |

### Example: Transactional Outbox

```mermaid
flowchart TD
    service["Payment Service"] --> transaction["Single database transaction"]
    subgraph postgres["PostgreSQL"]
        payment["Payment table"]
        outbox["Outbox table"]
    end
    transaction --> payment
    transaction --> outbox
    outbox --> relay["Outbox Relay"]
    relay --> kafka["Kafka"]
```

Business data and events are persisted atomically. A separate relay publishes the events to Kafka. Consumers still need idempotency.

## Trade-offs

Durable coordination improves recoverability; it adds state, duplicate handling, delayed visibility, and compensation complexity.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Assuming compensation reverses every real-world effect, publishing before a local commit is secured, and confusing integration events with an authoritative event history.

## Verification

Test local rollback, relay failures, duplicate effects, partial workflow completion, and recovery from interrupted processing.
