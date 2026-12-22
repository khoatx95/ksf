# 2. Architecture principles

## What

Architecture principles define ownership, dependency direction, and boundaries between parts of a system.

## Why

They reduce accidental coupling and keep business behavior understandable as integrations and services evolve.

## Where

Apply them at domain, application, adapter, module, service, and data-ownership boundaries.

## When

Use them when defining a service, introducing an integration, or changing an existing boundary.

## How

```mermaid
flowchart TD
    clients["External Clients / Systems"] --> inbound["Inbound Adapters<br/>REST · Kafka · Scheduler"]
    inbound --> application["Application Layer<br/>Use Cases · Orchestration · Ports"]
    application --> domain["Domain Layer<br/>Business Rules · Models · Invariants"]
    application -.-> outbound["Outbound Adapters<br/>PostgreSQL · Redis · Kafka · HTTP"]
```

Hexagonal architecture: business logic remains independent of infrastructure through ports and adapters.

| Principle | Engineering standard |
|---|---|
| Dependency Inversion | Core business logic must not depend on infrastructure implementations |
| Domain-Driven Design | Organize complex systems around business domains |
| Explicit Boundaries | Define clear module and service responsibilities |
| Framework Independence | Keep domain models independent of Spring where practical |
| API First | Define contracts before implementing integrations |
| Statelessness | Avoid instance-local client session state |
| Evolutionary Architecture | Allow architecture to evolve with business requirements |
| Independent Deployability | Minimize deployment dependencies between services |
| Data Ownership | Each service owns its business data |

## Trade-offs

Explicit boundaries improve isolation and independent evolution; additional interfaces and service boundaries add coordination and operational cost.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#architecture).

## Anti-patterns

Letting infrastructure dictate the domain, sharing another service's tables, and introducing distributed boundaries without a business responsibility.

## Verification

Inspect dependency direction and ownership; verify architecture rules and compatibility across affected interfaces.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
