# 2. Architecture standards

## What

Architecture standards define permitted dependencies, ownership boundaries, and design documentation.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address erosion of the selected architecture and coupling that bypasses agreed responsibilities.

## Where

Apply them between packages, modules, layers, services, and data owners, with decisions and diagrams in repository documentation.

## When

Use the rules that match the selected architecture when adding dependencies or changing boundaries.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| Dependency direction | Control dependencies between layers |
| Module boundaries | Prevent unauthorized module coupling |
| Package structure | Standardize project organization |
| Layer responsibilities | Separate business and technical concerns |
| Service ownership | Define service responsibilities |
| Data ownership | Define who owns and modifies data |
| Architecture Decision Records (ADR) | Document architectural decisions |
| C4 model | Standardize architecture visualization |

Common enforcement tool: ArchUnit.

Architecture standards should depend on the selected architecture. For example, Hexagonal Architecture and traditional Layered Architecture require different dependency rules.

## Trade-offs

Enforceable boundaries make change safer; rigid or mismatched rules can obstruct justified designs and require scoped exceptions.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Applying incompatible dependency rules to one module, permitting shared-table access without a decision, and letting diagrams diverge from implementation.

## Verification

Inspect dependency graphs, run relevant architecture checks, and confirm diagrams and decision records reflect the implemented ownership boundaries.
