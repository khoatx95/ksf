# 9. Microservice patterns

## What

Patterns for organizing and operating distributed backend services.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address finding instances, coordinating interfaces, managing migrations, and exposing service health.

## Where

Apply them at API gateways, service clients, deployment infrastructure, and legacy-system transition boundaries.

## When

Use them when distributed service topology or migration requirements need an explicit supporting mechanism.

## How

| Pattern | Purpose |
|---|---|
| API Gateway | Provide a unified entry point |
| Backend for Frontend (BFF) | Provide client-specific APIs |
| Service Discovery | Locate service instances dynamically |
| Client-Side Load Balancing | Select target service instances |
| API Composition | Combine responses from multiple services |
| Sidecar | Provide auxiliary functionality alongside an application |
| Ambassador | Proxy external network communication |
| Strangler Fig | Incrementally replace legacy systems |
| Branch by Abstraction | Incrementally replace internal implementations |
| Health Check | Detect service health |
| Leader Election | Select a coordinating instance |
| Externalized Configuration | Separate configuration from application code |
| Consumer-Driven Contract | Verify service compatibility |

## Trade-offs

Shared entry points and infrastructure reduce repeated integration work; they add dependencies, operational complexity, and potential bottlenecks.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Duplicating platform discovery without a separate need, making a gateway own unrelated business rules, and migrating consumers without compatibility evidence.

## Verification

Verify routing and discovery during changes, consumer contracts, health behavior, and traffic or data transitions during migration.
