# 2. Application architecture

## What

Microservices Architecture organizes the application into services aligned with business capabilities.

## Why

It establishes independent ownership and deployment boundaries for business behavior and data.

## Where

Services communicate through published APIs or events, and each service uses Hexagonal Architecture internally.

| Concern | Approach |
|---|---|
| Service boundaries | Align responsibilities with business capabilities |
| Data ownership | Access another service's data through its published APIs or events |
| Deployment | Allow services to be deployed and evolved independently |
| Communication | Use request-response for synchronous operations and events for asynchronous workflows |
| Failure handling | Account for partial failures across service boundaries |

## When

Use **Microservices Architecture** to organize the application as independently deployable services aligned with business capabilities. Apply this selected architecture when defining service responsibilities or changing cross-service interactions.

## How

Each service owns its business logic and data, and exposes explicit contracts for interaction with other services. Apply Hexagonal Architecture within each service.

### Architecture declaration

Each Java service declares, in `services/<name>/architecture.json`, the communication
styles it takes part in (`request-response`, `event-driven`) and the data architectures
of the capabilities it owns (`crud`, `event-sourcing`; empty when it owns no data). The
declaration must agree with its adapters and contracts: HTTP endpoints need an OpenAPI
contract, published or consumed events need an AsyncAPI contract, and persistence needs
a declared data architecture
([DEC-003](../decisions/DEC-003-architecture-fitness-functions.md)).

The declaration also lists the engineering patterns the service adopts, by their
[pattern registry](../patterns/13-pattern-verification.md#declaring-patterns) IDs.
Two declared patterns whose relationship needs a scoped decision must cite a decided
record ([DEC-005](../decisions/DEC-005-pattern-enforcement.md)).

A service never depends on another service's build artifacts; it uses the other
service's published API or events.

### C4 model

The services, their databases and how they call each other are modelled in
[c4/workspace.dsl](c4/workspace.dsl) (Structurizr DSL): a system context and a container
view. `scripts/check-c4.py` validates it with the Structurizr CLI and fails when a service
under `services/` is not a container of the model
([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K8). A new service, database or
call between services updates the model in the same change.

## Trade-offs

Separate ownership supports independent evolution; remote communication adds latency, partial failures, and operational coordination.

## Anti-patterns

Sharing another service's tables, splitting one responsibility across tightly coordinated deployments, and assuming a cross-service operation is one local transaction.

## Verification

Verify ownership boundaries, consumer compatibility, independent deployment behavior, and handling of remote failure or delayed messages.

The [architecture registry](05-architecture-verification.md) maps each concern above to
its fitness function: ArchUnit service isolation, the declaration and build policies,
and contract compatibility gates. Data ownership in the database, deployment
independence and failure handling need running services and remain not yet
applicable.
