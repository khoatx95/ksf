# 13. Principle verification

## What

Principle verification connects each engineering principle in documents
[01](01-fundamental-engineering-principles.md) to
[11](11-software-factory-principles.md) to the deterministic checks that produce
evidence about it. The chain is: principle, then the standard or rule it implies,
then the verifier, then the evidence, then the quality gate.

The machine-readable [principle registry](../../config/principles/registry.json)
holds one entry per principle. Each entry records:

- the candidate tools and verification target from the tool catalog the user
  supplied (an export titled "Spring Boot Engineering Principles and Deterministic
  Tools");
- the enforcement level and status;
- the verifiers this repository actually runs;
- what those verifiers leave unverified.

## Why

A principle without a verifier depends on reviewers remembering it. The
[standards](../standards/README.md#verification) require every mandatory standard
to have a corresponding verification mechanism. A catalog of tools does not by
itself show which checks exist, which only report, and which cannot run yet. The
registry makes that explicit and keeps it accurate as principles and tools change.

## Where

| Artifact | Purpose |
|---|---|
| [config/principles/registry.json](../../config/principles/registry.json) | Principle to verifier mapping, with state and unverified scope |
| [config/schemas/principle-registry.schema.json](../../config/schemas/principle-registry.schema.json) | Registry structure |
| `scripts/check-principles.py` | Registry validator; CI job `registry` |
| [DEC-001](../decisions/DEC-001-principle-verification-tooling.md) | Which tools were adopted, the report-only coverage and mutation metrics, SpotBugs not adopted |
| [DEC-002](../decisions/DEC-002-vulnerability-and-api-compatibility-gates.md) | Gates: CRITICAL vulnerabilities with a fix, and breaking API changes, fail unless a decided record accepts them |
| `.github/workflows/principle-verification.yml` | CI jobs for the verifiers added by DEC-001 |
| [Verification follow-ups](../follow-ups/01-verification-follow-ups.md) | Deferred and not-yet-applicable entries, grouped by the `trigger` that lets them apply |

Verifiers and their guides:

| Verifier | Check | Principles (examples) |
|---|---|---|
| [ArchUnit](../../config/archunit/README.md): hexagonal and code-principle rules | `./scripts/check-architecture.sh` | Dependency Inversion, Framework Independence, Explicit Dependencies, Encapsulation, Consistent Error Handling |
| [PMD](../../config/pmd/README.md): structure, complexity, unused code, resources; CPD | `./scripts/check-structure.sh`, `./scripts/check-duplication.sh` | SOLID (SRP), KISS, YAGNI, Resource Lifecycle Management, DRY (report-only) |
| [Checkstyle and google-java-format](../../config/checkstyle/README.md) | `./scripts/check-style.sh` | Consistent Naming, Convention over Configuration, Standardization |
| [Semgrep](../../config/semgrep/README.md) | `./scripts/check-semgrep.sh` | Externalized Configuration, Secrets Management, Sensitive Data Protection, Input Sanitization, Data Confidentiality (DEC-008) |
| [Gitleaks](../../config/gitleaks/README.md) | `./scripts/check-secrets.sh` | Secrets Management, Shift Left |
| [Trivy](../../config/trivy/README.md) | `./scripts/check-dependencies.sh` | Dependency Security (CRITICAL or HIGH with a fixed version, and forbidden licenses, fail; DEC-008) |
| [Spectral and openapi-diff](../../config/spectral/README.md) | `./scripts/check-api.sh` | API First, Consistent Error Handling (RFC 9457), backward compatibility |
| [Conftest and JSON Schema](../../config/conftest/README.md) | `./scripts/check-policies.sh` | Policy as Code, Standardization, Health Awareness, Structured Logging (DEC-013 K11) |
| [SQLFluff and schema conventions](../../config/sql/README.md) | `./scripts/check-sql.sh` | Schema Evolution, Data Integrity (DEC-013 K11) |
| [JaCoCo and PIT](../../config/test-quality/README.md) | `python3 scripts/check-test-quality.py` | Regression Prevention, Test Behavior (report-only) |
| [k6](../../config/k6/README.md) | `./scripts/check-performance.sh` | Capacity Awareness, Tail Latency Awareness (once services exist) |
| [SonarQube](../../config/sonarqube/README.md) | `python3 scripts/check-quality.py` | Quality Gates |

Tool versions and checksums: [config/tools](../../config/tools/README.md).

## When

Consult the registry when changing a principle, adding or changing a verifier, or
judging what evidence a change has. Update it in the same change as the principle
or the verifier. The validator fails on any drift.

## How

### Enforcement levels

| Level | Mechanism | Examples |
|---|---|---|
| L1 | Static verification | ArchUnit, PMD, Checkstyle, Semgrep |
| L2 | Behavioral verification | JUnit, Testcontainers, Pact |
| L3 | Policy verification | OPA, Conftest, Kyverno |
| L4 | Runtime verification | Prometheus, k6, fault-injection tests |

`enforcement` is the catalog's view of what is achievable:

- `direct`: a concrete rule can be enforced automatically.
- `partial`: tools verify measurable aspects of the principle.
- `manual`: engineering judgment remains necessary.

Direct enforcement guarantees the specified rule, not the whole abstract principle.

### States

| State | Meaning | Validator rule |
|---|---|---|
| `enforced` | At least one verifier fails CI on a violation | Needs a gating verifier whose check runs in a workflow |
| `report-only` | A verifier runs and reports, but no threshold is decided | Has verifiers; none gates |
| `deferred` | A static verifier exists in the catalog but is not adopted | No verifiers; needs a `trigger` |
| `not-yet-applicable` | Needs running services, APIs, data stores or deployments that do not exist yet | Harness verifiers allowed (k6); needs a `trigger` |
| `manual` | Judgment only | No verifiers |

### Rules and verifiers

Each verifier names a tool, a rule that must exist in that tool's configuration, the
check script, and whether it gates. Rule IDs that the repository defines are stable:

- ArchUnit: `CODE-*` (in `PrincipleRules`).
- Semgrep: `kbi.*`.
- Spectral: `kbi-*`.
- Conftest: package `kbi.services`.

### Changing the registry

1. Change the principle in its knowledge document and the registry entry together.
2. Adopting a verifier, threshold or gate that is not covered by a recorded decision
   follows the [decision workflow](../decisions/README.md). Do not mark a principle
   `enforced` by inventing a threshold.
3. Run `python3 scripts/check-principles.py`. If the validator itself changed, also
   run `python3 scripts/test-principles.py`.

Catalog entries that have no principle in documents 01–11 are not tracked. Examples
are Strong Consistency, Connection Pooling, Data Minimization and Developer Autonomy.
Add the principle to the relevant document first if one becomes a requirement.

## Trade-offs

Deterministic verifiers give repeatable evidence and fast feedback. Each one adds
maintenance, configuration and false positives, and can create a false sense of
compliance when it checks only one aspect. Report-only verifiers give visibility
without a decided threshold, but nothing stops a regression. Version pinning makes
results reproducible. Vulnerability databases still change, so a dependency scan can
give a different result on a later day without any code change.

## Anti-patterns

- Marking a principle `enforced` when only one measurable aspect is checked, without
  recording what remains unverified.
- Treating passing fixtures as evidence about applications that do not exist yet.
- Adding a gate with an invented threshold.
- Suppressing findings to make a gate pass.
- Listing a tool in the registry without a rule and a failing fixture.
- Updating a principle without updating its registry entry.

## Verification

- Run `python3 scripts/check-principles.py`. It checks that:
  - every principle has exactly one entry;
  - each state matches its verifiers;
  - every referenced rule exists in its tool's configuration;
  - every gating check runs in CI.
- `python3 scripts/test-principles.py` shows that the validator detects each kind of
  drift.
- Each verifier's self-test, `scripts/test-*.py`, shows that its rules fail on a
  violating fixture and pass on a clean one. These results say nothing about
  applications until applications exist under `services/`.
- What each entry leaves unverified is recorded in its `unverified` field. The
  catalog's verification limitations still apply: whether a solution is simple
  enough, a feature needed, or a domain model right remains a review question.
