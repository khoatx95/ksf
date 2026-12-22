# 3. Domain-Driven Design patterns

## What

Patterns for modeling complex business requirements.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address business rules scattered across technical layers and models that mix unrelated business meanings.

## Where

Apply them within bounded contexts, domain models, application services, and integrations with external models.

## When

Use them where domain complexity and business invariants justify explicit modeling.

## How

| Pattern | Purpose | Example |
|---|---|---|
| Entity | Represent objects with identity | Order, Payment |
| Value Object | Represent values without independent identity | Money, Address |
| Aggregate | Define a consistency boundary | Order and OrderItems |
| Aggregate Root | Control access to an aggregate | Order |
| Domain Service | Implement domain logic spanning objects | PricingDomainService |
| Domain Event | Represent a meaningful business occurrence | PaymentCompleted |
| Application Service | Orchestrate business use cases | CreatePaymentService |
| Anti-Corruption Layer | Protect the domain from external models | ExternalBankAdapter |
| Bounded Context | Define an independent domain model boundary | Payment, Inventory |

```mermaid
flowchart TD
    inbound["Controller / Inbound Adapter"] --> application["Application Service"]
    subgraph domain["Domain"]
        aggregate["Aggregate"]
        service["Domain Service"]
        event["Domain Event"]
    end
    application --> aggregate
    application --> service
    aggregate -.-> event
    application --> repository["Repository Port"]
```

Example of combining application and DDD patterns within a hexagonal backend.

## Trade-offs

Rich models clarify ownership and invariants; they require modeling effort and may overcomplicate straightforward data management.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Treating every database relationship as one aggregate, allowing unrestricted mutation, and importing an external model directly into the core domain.

## Verification

Verify aggregate invariants and value semantics, exercise business state transitions, and review context boundaries with the relevant requirements.
