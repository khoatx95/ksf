# 13. Pattern verification

## What

Pattern verification connects each engineering pattern in documents
[01](01-object-oriented-design-patterns.md) to
[10](10-security-and-observability-patterns.md) to the evidence that it is applied
correctly where a service uses it. Where no check can produce that evidence yet, the
registry records why: the service has not adopted the pattern, an infrastructure
trigger such as a database has not arrived, or a convention is still undecided.

The machine-readable [pattern registry](../../config/patterns/registry.json) holds:

- one entry per row of the pattern tables, with an ID `<group>/<pattern>`, for example
  `resilience/circuit-breaker`;
- the catalog the user supplied ("Spring Boot Engineering Patterns — Deterministic
  Enforcement Catalog"): its coverage labels, candidate tools and rule;
- the state of each entry, the checks that enforce it, and what remains unverified;
- a copy of the 52 relationships of the [pattern conflicts catalog](12-pattern-conflicts.md),
  with the registry patterns on each side.

The checks were adopted in [DEC-005](../decisions/DEC-005-pattern-enforcement.md).

## Why

Patterns, unlike standards, are optional. The
[pattern catalog](11-software-factory-pattern-catalog.md) calls its adoption levels
proposals, and frameworks enable patterns without proving that they are used correctly.
So a check either verifies a structure the code architecture already requires, or
applies once a service adopts the pattern. The registry keeps those cases apart, and its
validator fails when the knowledge and the registry drift apart.

The relationship catalog names combinations that need a scoped decision. Without a
declaration of the patterns each service uses, nothing would notice when a service
combines, for example, Retry and Circuit Breaker without deciding their order (PAT-016).

## Where

| Artifact | Purpose |
|---|---|
| [config/patterns/registry.json](../../config/patterns/registry.json) | Patterns, their verification, and the relationships |
| [config/schemas/pattern-registry.schema.json](../../config/schemas/pattern-registry.schema.json) | Registry structure |
| `scripts/check-pattern-registry.py` | Registry validator; CI job `registry` in `pattern-verification.yml` |
| `services/<name>/architecture.json` `patterns`, `patternDecisions` | The patterns a service adopts, and the decisions approving their combinations |
| [Verification follow-ups](../follow-ups/01-verification-follow-ups.md) | Deferred and not-yet-applicable patterns, grouped by trigger |

Checks added for the patterns:

| Check | Patterns | Enforces |
|---|---|---|
| ArchUnit `PATTERN-PERSISTENCE-ADAPTER` ([rules](../../config/archunit/README.md#engineering-patterns)) | Repository, Service Layer, Data Transfer Object | No JPA, Hibernate ORM, JDBC or Spring Data repository types in inbound adapters |
| ArchUnit `PATTERN-PORT-IMPLEMENTATIONS` | Adapter, Ports and Adapters, Service Layer, Application Service | Every inbound port has a class in `application.service`; every outbound port has one in `adapter.out` |
| ArchUnit `PATTERN-STATELESS-SINGLETON` | Singleton | No non-final instance fields in Spring singleton beans |
| Conftest [patterns.rego](../../config/conftest/policy/patterns.rego), Semgrep `kbi.java.mapstruct-unmapped-target-policy` | Data Mapper | MapStruct builds fail on unmapped target fields |
| Conftest [patterns.rego](../../config/conftest/policy/patterns.rego) | All, through the declarations | Declared patterns exist; declared combinations with a mutually exclusive, conflicting, conditional or redundant relationship cite a decided record; Event Sourcing agrees with `data` |

Other enforced patterns reuse earlier checks: the hexagonal ArchUnit rules and
`CODE-EXPLICIT-DEPENDENCIES` (Dependency Injection, Ports and Adapters, Domain Service,
Anti-Corruption Layer, Bounded Context), and Gitleaks and Semgrep secret rules
(Externalized Configuration, Secret Rotation).

## When

Consult the registry when:

- a service adopts a pattern: declare it in `architecture.json`, then follow the
  pattern's entry, for example tests to write or a convention to decide;
- a pattern document or its table changes;
- a check is added or changed.

Update the registry in the same change. When a trigger arrives, follow the
[verification follow-ups](../follow-ups/01-verification-follow-ups.md).

## How

### States

The states and their validator rules are those of the
[standards registry](../standards/14-standards-verification.md#states). In addition,
an `enforced` pattern entry must say in `unverified` what its checks leave to tests or
review: a structural rule never proves the pattern's behavior.

Most pattern rules in the catalog are behavioral (`B`). They become not yet applicable
entries with the trigger that makes them testable. Entries whose structural rule needs a
designation, for example which classes are value objects, are `deferred` with the
trigger `pattern-adoption`. Decide the convention when a service declares the pattern,
and do not invent one in advance.

### Declaring patterns

Every Java service lists the patterns it adopts:

```json
{
  "patterns": ["resilience/retry", "resilience/circuit-breaker"],
  "patternDecisions": [
    {"relationship": "PAT-016", "decision": "knowledge/decisions/DEC-NNN-retry-and-breaker.md"}
  ]
}
```

A relationship needs a decision when the service declares a pattern on each of its
sides and its type is not complementary. Only 13 of the 52 relationships can trigger,
because the others are complementary or have a requirement on one side, such as
PAT-006 Write-Behind and Strong Consistency. Those stay review items under the
[conflict workflow](12-pattern-conflicts.md#when-to-ask-for-a-decision).

The cited record must be decided and contain the service's scope:

```pattern-decision
{"service": "orders", "relationship": "PAT-016"}
```

A citation for a relationship the declared patterns do not trigger also fails, so stale
citations are removed.

### Changing the registry

1. Change the pattern in its document and the registry entry together. A new
   relationship in [12-pattern-conflicts.md](12-pattern-conflicts.md) needs its copy in
   the registry.
2. A new check or convention that no recorded decision covers goes through the
   [decision workflow](../decisions/README.md).
3. Run `python3 scripts/check-pattern-registry.py`. If the validator changed, also run
   `python3 scripts/test-pattern-registry.py`. Then regenerate the follow-ups with
   `python3 scripts/follow-ups.py`.

## Trade-offs

Structural rules run on every change and need no running service. They cover only the
shape of a pattern; its behavior needs tests that exist only with a service. The
declaration turns the relationship catalog into a gate, but it is only as complete as
the service keeps it: an undeclared pattern is not checked.

## Anti-patterns

- Marking a pattern `enforced` because a framework supports it.
- Making a pattern mandatory because the catalog lists a tool for it.
- Inventing a designation convention before any service uses the pattern.
- Using a pattern without declaring it, which skips the relationship check.
- Citing one decision for every relationship, without the service's scope.

## Verification

- Run `python3 scripts/check-pattern-registry.py`. It checks:
  - that every pattern row is covered exactly once, with the derived ID;
  - that states match their verifiers, and every rule exists and runs in CI;
  - that every ArchUnit `PATTERN-*` rule is used by an entry;
  - that the relationships match the Markdown catalog.
- `python3 scripts/test-pattern-registry.py` shows that the validator detects each kind
  of drift.
- Each new check's self-test shows that it fails on a violating fixture and passes on a
  clean one:
  - `PatternRulesTest` (through `python3 scripts/test-architecture.py`);
  - `test-policies` with the Conftest unit tests;
  - `test-semgrep`.

  These results say nothing about services until services exist under `services/`.
