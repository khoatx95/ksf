# 4. Data architecture

## What

Data architecture defines whether current records or an event history are authoritative for a business capability.

## Why

It separates ordinary state management from requirements to reconstruct historical state and replay changes.

## Where

It applies within the owning service's persistence model, write path, event history, and derived read models.

## When

Select the data architecture according to whether a business capability requires standard data management or historical state reconstruction. Choose CRUD for standard current-state management or Event Sourcing when historical reconstruction justifies it.

| Approach | Use case | Authoritative data |
|---|---|---|
| CRUD | Standard data management | Records representing current state |
| Event Sourcing | Historical state reconstruction | An ordered history of persisted domain events |

## How

### CRUD

Use create, read, update, and delete operations for standard data management. Store current state directly and protect business invariants through validation, transactions, and database constraints.

### Event Sourcing

Persist state changes as an ordered sequence of domain events. Reconstruct an entity's state by replaying its events up to the desired point in its history. Read models can provide queryable views derived from those events.

Event Sourcing requires explicit handling of event evolution, concurrent writes, and replay behavior. Publishing events for asynchronous communication does not by itself make a service event sourced; the persisted event history must be the source of truth for its state.

## Trade-offs

CRUD simplifies direct updates; Event Sourcing supports reconstruction but adds event evolution, replay, and projection complexity.

## Anti-patterns

Treating both records and events as independent authorities, using event publication alone as evidence of Event Sourcing, and replaying events without accounting for side effects.

## Verification

For CRUD, verify constraints and transaction behavior. For Event Sourcing, verify event evolution, concurrent writes, deterministic reconstruction, and projection recovery.

A service with a persistence adapter declares its data architecture in
`architecture.json` ([DEC-003](../decisions/DEC-003-architecture-fitness-functions.md)).
Whether a capability is really event sourced remains a review question. The behavioral
checks above need running services; see the
[architecture registry](05-architecture-verification.md).
