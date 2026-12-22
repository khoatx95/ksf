# 2. Application design patterns

## What

Patterns for organizing application logic and communication between components.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address mixed responsibilities and tight coupling between application behavior and technical implementations.

## Where

Apply them in the application layer, repository ports and adapters, request or response models, and use-case pipelines.

## When

Use them when coordinating a business operation or separating a contract from its implementation.

## How

| Pattern | Purpose | Implementation |
|---|---|---|
| Dependency Injection | Reduce dependency coupling | Constructor injection |
| Repository | Abstract data access | Spring Data JPA |
| Service Layer | Coordinate application operations | `@Service` |
| Data Transfer Object | Transfer data across boundaries | Java Record |
| Data Mapper | Separate object and persistence representations | Hibernate, MapStruct |
| Unit of Work | Coordinate persistence changes | JPA Persistence Context |
| Specification | Encapsulate reusable query criteria | JPA Specification |
| Ports and Adapters | Isolate business logic from infrastructure | Java interfaces and adapters |
| CQRS | Separate read and write responsibilities | Command and query services |
| Pipeline | Process data through sequential stages | Validation and transformation |

## Trade-offs

Clear interfaces improve testing and replacement; extra mapping and indirection can duplicate simple responsibilities.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Adding generic data-access layers that only forward calls, placing business orchestration in controllers, and applying CQRS without a distinct read/write need.

## Verification

Test use-case outcomes, mapping and validation boundaries, transaction behavior, and the direction of dependencies.
