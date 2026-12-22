# 5. Architecture verification

## What

Architecture verification connects each architectural constraint in documents
[01](01-code-architecture.md) to [04](04-data-architecture.md) to a fitness function:
an executable check that fails when the constraint is violated. Where no check can
decide a constraint, the constraint names its manual review instead.

The machine-readable [architecture registry](../../config/architecture/registry.json)
holds one entry per constraint (`ARCH-NNN`). Each entry records:

- the knowledge it comes from: a table row or a section of documents 01–04;
- its verification level and state;
- the checks that enforce it;
- the manual review that covers the rest, or when a not-yet-applicable check starts to
  apply.

The checks were adopted in
[DEC-003](../decisions/DEC-003-architecture-fitness-functions.md), based on the tool
catalog the user supplied ("Spring Boot Architecture Enforcement").

## Why

Architecture erodes one dependency at a time, and reviewers miss individual imports.
The governing rule from the catalog is that every mandatory architectural constraint
must have an executable fitness function or an explicitly documented manual review. A
catalog of tools does not show which constraints are checked, which need judgment, and
which cannot be checked until services run. The registry makes that explicit, and its
validator fails when the knowledge and the registry drift apart.

## Where

| Artifact | Purpose |
|---|---|
| [config/architecture/registry.json](../../config/architecture/registry.json) | Constraint to fitness-function mapping |
| [config/schemas/architecture-registry.schema.json](../../config/schemas/architecture-registry.schema.json) | Registry structure |
| [config/architecture/tests.json](../../config/architecture/tests.json) | The [architecture test catalog](06-architecture-tests.md): each catalog rule ID to its checks ([DEC-006](../decisions/DEC-006-architecture-tests.md)) |
| `scripts/check-architecture-registry.py` | Validator for both registries; CI job `registry` |
| [DEC-003](../decisions/DEC-003-architecture-fitness-functions.md) | Adopted checks: package cycles, architecture declaration, AsyncAPI contracts, Maven and Enforcer |
| [Verification follow-ups](../follow-ups/01-verification-follow-ups.md) | Not-yet-applicable constraints, grouped by the `trigger` that lets them apply |

Fitness functions by verification level:

| Level | Check | What it enforces |
|---|---|---|
| Specification | `./scripts/check-policies.sh`: [architecture.schema.json](../../config/schemas/architecture.schema.json), [architecture.rego](../../config/conftest/policy/architecture.rego) | The declared communication and data architecture agrees with adapters and contracts |
| Source | `./scripts/check-architecture.sh`: [ArchUnit](../../config/archunit/README.md) | Responsibility packages, dependency direction, ports, core independence, adapter separation, bootstrap isolation, service isolation, no package cycles; Spring component placement, naming, wiring and transactions (DEC-006) |
| Build | `./scripts/check-policies.sh`: [build.rego](../../config/conftest/policy/build.rego); each service build: [Maven Enforcer](../../config/maven/README.md) | Maven wrapper, shared Enforcer rules, banned obsolete libraries, no dependency on another service's artifacts |
| Contract | `./scripts/check-api.sh`: [Spectral, openapi-diff, @asyncapi/diff](../../config/spectral/README.md) | Valid OpenAPI and AsyncAPI contracts, and no unapproved breaking change |
| Integration, deployment, runtime | Not yet applicable | Data ownership, failure handling, event processing, CRUD and Event Sourcing behavior |

ArchUnit violation messages start with the rule ID (`ARCH-SOURCE-STRUCTURE`,
`ARCH-NO-PACKAGE-CYCLES`, and so on) that the registry cites.

## When

Consult the registry when changing an architecture document, adding or changing a
fitness function, or judging what evidence a change has. Update it in the same change.
The validator fails when a table row in documents 01–04 has no entry.

## How

### States

| State | Meaning | Validator rule |
|---|---|---|
| `enforced` | At least one check fails CI on a violation | Needs a gating verifier whose check runs in a workflow |
| `report-only` | A check runs and reports, but does not fail | Has verifiers; none gates |
| `not-yet-applicable` | Needs running services, databases, brokers or deployments | Needs `applicableWhen` and a `trigger`; no gating verifier |
| `manual` | Judgment only | Needs `manualReview`; no verifiers |

An `enforced` entry may also name a `manualReview` for the part no check decides, for
example whether business rules live in the domain. `unverified` records known gaps.

### Sources and coverage

A source is `{"document", "row"}` (the first cell of a table row, exactly as written) or
`{"document", "section"}` (a heading anchor). Every table row in documents 01–04 must be
cited by at least one entry. Constraints stated in prose cite their section.

### Changing the registry

1. Change the constraint in its architecture document and the registry entry together.
2. A new check, threshold or tool that no recorded decision covers goes through the
   [decision workflow](../decisions/README.md). Do not mark a constraint `enforced` by
   inventing a rule.
3. Run `python3 scripts/check-architecture-registry.py`. If the validator changed, also
   run `python3 scripts/test-architecture-registry.py`.

Catalog entries for architectures this repository has not selected, such as Layered,
Clean, Onion, Vertical Slice, Modular Monolith, SOA, Reactive and Batch, are not tracked.
DEC-003 lists the tools it did not adopt.

## Trade-offs

Executable fitness functions give repeatable evidence on every change. Each one adds
configuration and fixtures to maintain, and a passing check covers only the rule it
encodes. Static checks cannot establish correct business boundaries, service
granularity, independent deployability or production behavior. The registry keeps those
visible as manual reviews or not-yet-applicable entries instead of implying coverage.

## Anti-patterns

- Marking a constraint `enforced` because a related check exists, without recording what
  remains a manual review.
- Treating passing fixtures as evidence about services that do not exist yet.
- Adding a table row to an architecture document without a registry entry, or the
  reverse.
- Declaring an architecture in `architecture.json` that the code and contracts do not
  follow.
- Adopting a catalog tool for an architecture style that is not selected.

## Verification

- Run `python3 scripts/check-architecture-registry.py`. It checks:
  - that every table row in documents 01–04 is covered, and every rule of the
    [architecture test catalog](06-architecture-tests.md) has exactly one entry in
    `tests.json`;
  - that every cited row and section exists;
  - that each state matches its verifiers;
  - that every rule exists in its tool's configuration, and every gating check runs in CI.
- `python3 scripts/test-architecture-registry.py` shows that the validator detects each
  kind of drift.
- Each fitness function's self-test shows that it fails on a violating fixture and passes
  on a clean one:
  - `test-architecture`, which includes `PackageCyclesTest`;
  - `test-policies`, `test-api` and `test-maven-enforcer`.

  These results say nothing about services until services exist under `services/`.
