# 1. Fundamental engineering principles

## What

Fundamental principles guide the design of responsibilities, dependencies, and state.

## Why

They address duplicated knowledge, unnecessary complexity, hidden coupling, and unpredictable changes.

## Where

Apply them within classes, modules, domain models, and the boundaries between business logic and infrastructure.

## When

Use them when implementing behavior, reviewing code, or deciding whether an abstraction is justified.

## How

| Principle | Application |
|---|---|
| SOLID | Maintainable and extensible components |
| DRY | Avoid duplicating business knowledge |
| KISS | Prefer simple solutions over unnecessary complexity |
| YAGNI | Avoid implementing speculative requirements |
| Separation of Concerns | Separate business logic from infrastructure |
| Single Source of Truth | Establish authoritative ownership of data |
| High Cohesion | Group closely related responsibilities |
| Loose Coupling | Minimize dependencies between components |
| Fail Fast | Detect invalid states as early as possible |
| Principle of Least Surprise | Ensure consistent and predictable behavior |
| Convention over Configuration | Standardize common implementation patterns |
| Composition over Inheritance | Build behavior through composable components |
| Design by Contract | Define explicit inputs, outputs and invariants |
| Immutability | Minimize unintended state changes |

## Trade-offs

Clear responsibilities and shared knowledge improve maintainability; excessive abstraction and reuse can increase complexity and coupling.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#fundamental-engineering).

## Anti-patterns

Abstracting speculative needs, sharing unrelated domain logic only to remove duplication, and hiding state changes behind convenient interfaces.

## Verification

Review responsibility boundaries and change impact, then verify observable behavior and invariants with focused tests.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
