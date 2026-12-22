# 3. Code implementation principles

## What

Code implementation principles define how application behavior is expressed safely and explicitly.

## Why

They address hidden dependencies, invalid inputs, inconsistent failures, and resource or transaction leaks.

## Where

Apply them to controllers, application services, domain objects, configuration, and infrastructure adapters.

## When

Use them during implementation and review of request handling, state changes, and resource access.

## How

| Principle | Spring Boot practice |
|---|---|
| Explicit Dependencies | Constructor injection instead of field injection |
| Type Safety | Use enums, records and typed configuration |
| Encapsulation | Protect domain state and invariants |
| Input Validation | Jakarta Bean Validation at input boundaries |
| Consistent Error Handling | `@RestControllerAdvice` |
| Externalized Configuration | `@ConfigurationProperties` |
| Thin Controllers | Delegate business operations to application services |
| Explicit Transaction Boundaries | Define transactions at use-case boundaries |
| Resource Lifecycle Management | Release connections, streams and executors properly |
| Consistent Naming | Standardize package, class and method names |
| Avoid Hidden Side Effects | Make state-changing operations explicit |
| Explicit Nullability | Define and handle nullable values consistently |

## Trade-offs

Explicit contracts improve readability and testing; validation and boundary code add implementation work and must remain consistent.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#fundamental-engineering).

## Anti-patterns

Field injection that hides dependencies, business logic in controllers, implicit transaction boundaries, and nullable values without a defined contract.

## Verification

Check constructor dependencies, input and error contracts, transaction behavior, and resource cleanup on both success and failure paths.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
