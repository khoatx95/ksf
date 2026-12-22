# 1. Object-oriented design patterns

## What

Patterns for organizing classes, responsibilities, dependencies, and object behavior.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address recurring changes in algorithms, construction, lifecycle, and interaction between classes.

## Where

Apply them inside service modules, domain implementations, and adapters where object-level collaboration occurs.

## When

Use a pattern when a concrete variation or collaboration problem matches its purpose.

## How

| Pattern | Purpose | Spring Boot example |
|---|---|---|
| Singleton | Maintain one instance per scope | Default Spring bean scope |
| Factory | Encapsulate object creation | Payment processor factory |
| Builder | Simplify complex object creation | DTO and domain object construction |
| Strategy | Select interchangeable algorithms | Payment processing strategies |
| Template Method | Define a reusable workflow | Data processing workflow |
| Adapter | Connect incompatible interfaces | Third-party API integration |
| Facade | Simplify a complex subsystem | Payment service facade |
| Decorator | Extend behavior without modifying implementation | Logging and caching wrappers |
| Proxy | Control access to an object | Spring AOP, `@Transactional` |
| Observer | Notify interested components | `ApplicationEventPublisher` |
| Chain of Responsibility | Process requests through multiple handlers | Spring Security filter chain |
| Command | Encapsulate an operation | CreateOrderCommand |
| State | Change behavior according to state | Payment lifecycle |

## Trade-offs

Reusable collaborations can simplify change; unnecessary factories, wrappers, or inheritance can obscure a simple implementation.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Selecting patterns to fill a checklist, using shared mutable singleton state without a concurrency contract, and adding extension points for speculative needs.

## Verification

Verify behavior through the public contract, including supported variants, lifecycle transitions, and relevant concurrent access.
