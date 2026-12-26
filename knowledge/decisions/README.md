# Engineering decisions

## What

Record user decisions about applicable
[principle conflicts](../principles/12-principle-conflicts.md),
[pattern relationships](../patterns/12-pattern-conflicts.md), and
[standards relationships](../standards/13-standard-conflicts.md) here. Existing
architecture documents remain standards; this directory tracks newly encountered
trade-offs and explicit exceptions without retrospectively inventing approvals.

## Why

Decision records preserve why a trade-off was chosen and who authorized it, so later work can reuse the outcome without inventing approval or repeatedly asking the same question.

## Where

Store actual decisions as `DEC-NNN-short-title.md` files in this directory and link them from the index.

### Decision index

When a concrete choice arises, create `DEC-NNN-short-title.md` using the next
unused number and add a row below. A single record may reference several conflict
IDs. Update both the record and index when its status changes.

Use `PC-NNN` for principle conflicts, `PAT-NNN` for pattern relationships, and
`STC-NNN` for standards relationships. A record may reference multiple catalogs
when one choice affects principles, patterns, and standards. Complementary
relationships do not require a record unless there is an actual unresolved
choice. Record scope precisely enough to distinguish operations, resources,
schemas, contracts, or profiles within the same service.

| Decision | Conflict IDs | Scope | Status |
|---|---|---|---|
| [DEC-001](DEC-001-principle-verification-tooling.md) Deterministic verification tooling for engineering principles | STC-001, STC-056, STC-061 | Repository verification tooling and Java applications under `services/` | decided |
| [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md) Vulnerability severity gate and API breaking-change gate | none (threshold choice) | Repository CI for services under `services/` | decided |
| [DEC-003](DEC-003-architecture-fitness-functions.md) Architecture fitness functions | STC-050, STC-051, STC-062 | Architecture checks for services under `services/` | decided |
| [DEC-004](DEC-004-standards-enforcement.md) Deterministic enforcement of engineering standards | STC-029, STC-057, STC-061 | Repository CI, Markdown documentation, and services under `services/` | decided |
| [DEC-005](DEC-005-pattern-enforcement.md) Deterministic verification of engineering patterns | PAT-043, PAT-047, PAT-001–PAT-052 | ArchUnit, Conftest and Semgrep checks for services under `services/` | decided |
| [DEC-006](DEC-006-architecture-tests.md) Architecture test catalog for Spring Boot services | none | ArchUnit, Conftest and Enforcer checks for services under `services/` | decided |
| [DEC-007](DEC-007-integration-tests.md) Integration test verification for Spring Boot services | PC-048, PC-050, PC-051, STC-055 | Integration tests, their evidence gate and CI for services under `services/` | decided |
| [DEC-008](DEC-008-security-quality-gates.md) Security quality gates for Spring Boot services | PC-041, PC-051, STC-059, STC-061 | Security tests, static security rules, vulnerability and license thresholds for services under `services/` | decided |
| [DEC-009](DEC-009-local-verification-hooks.md) Local verification in Git hooks instead of GitHub CI | STC-042, PC-048 | Git hooks, GitHub workflows and the registry definition of `enforced` for the whole repository; amended 2026-12-24: no pre-commit hook, CI on every pushed branch | decided |
| [DEC-010](DEC-010-sfpm-done-by-events.md) OPEN and DONE for PRDs, specs and milestones, completed by Kafka events in SFPM | STC-008, PAT-013, PAT-020, PAT-041, PC-038 | Two statuses for PRDs, specs and milestones; PRD and spec created with the requirement; DONE only through a consumed Kafka event, and final | decided |
| [DEC-011](DEC-011-event-payload-checks.md) Event payload validation and payload compatibility checks | STC-034, STC-008 | Runtime validation of event payloads against the AsyncAPI schema; a direction-aware payload compatibility gate | decided |
| [DEC-012](DEC-012-verification-warning-mode.md) Verification in warning mode | none (exception to DEC-009 and the gates) | Git hooks, CI workflows and local delivery: failures become warnings, secret scan included, until revoked; no history of results (amended 2026-12-16); revoked 2026-12-24: mode is `block` again | decided |
| [DEC-013](DEC-013-kept-factory-rules.md) Factory rules kept from removed decision records | none | Rules K1 to K47 of removed records, cited by policies, registries, scripts and documents | decided |
| [DEC-014](DEC-014-prd-immutability-and-decision-renumbering.md) PRD capability policies, approved PRD immutability, and sequential decision numbering | none | Repository PRD verification (`STD-DOC-09`), approved PRD immutability, one-time `PRD-001` migration amendment, and sequential `DEC-001..DEC-014` numbering | decided |
| [DEC-015](DEC-015-base-image-updates.md) Keeping digest-pinned base images up to date | PC-062 | Repository GitHub configuration and service Dockerfiles: deferred: no update tool; digests updated by hand | decided |
| [DEC-016](DEC-016-factory-identity.md) Identity provider, service name and project creation of the factory | STC-047 | `factory` service, its local deployment and tests: local Keycloak, any authenticated person creates projects; changes DEC-013 K11 Q13e | decided |
| [DEC-017](DEC-017-factory-object-storage-and-retention.md) Object storage and artifact retention of the factory | none | `factory` service: SeaweedFS locally through the S3 API and AWS SDK for Java; build logs and superseded code expire after 90 days, approved code after 365 | decided |
| [DEC-018](DEC-018-factory-malware-scanning.md) Malware scanning of content submitted to the factory | none | `factory` service: input endpoints and artifact use cases; OWASP ASVS V5.4.3 | decided |
| [DEC-019](DEC-019-factory-run-limits-and-transitions.md) Run limits, stopping and pausing of the factory | none | `factory` service run orchestrator: 3 attempts per step and 5 active runs per project, set by the operator only; every unfinished run can be stopped | decided |
| [DEC-020](DEC-020-factory-agent-access.md) MCP server, agent authentication and limits of the factory | STC-047 | `factory` MCP server: Spring AI, OAuth through Keycloak, one project per token; the request limit is on the MCP endpoint (exception to DEC-013 K11 Q13b) | decided |
| [DEC-021](DEC-021-factory-design-review.md) Design submission, console and approval of the factory | none | `factory` design stages and console: SQL migrations, React, passkeys verified by the factory, open questions block approval | decided |
| [DEC-022](DEC-022-factory-generated-code-rules.md) Standards, starters and review gates for generated products | none | Generated products: full repository standards, `@Tag` rule names, secrets, High findings and mutation score below 60% block | decided |
| [DEC-023](DEC-023-factory-build-sandbox.md) Build sandbox and library mirror of the factory | none | `sandbox-runner` service: hardened Docker containers, Reposilite proxy with an approved list | decided |
| [DEC-024](DEC-024-factory-shipping-and-returns.md) Pauses, publishing, events and existing projects of the factory | none | `factory`: email reminders, GitHub REST API, Java CLI, no automatic runs, pause on contract or migration changes on `main` | decided |
| [DEC-025](DEC-025-factory-implementation-choices.md) Choices made while implementing PRD-003 to PRD-014, for review | none | `factory`: what the PRDs leave open, decided by Claude under the owner's instruction and accepted by the owner | decided |
| [DEC-026](DEC-026-factory-resilience-composition.md) Factory resilience pattern composition | PAT-016, PAT-018, PAT-021 | `factory`: Retry, Circuit Breaker, Rate Limiter and Timeout on its outbound calls, MCP endpoint and job steps | decided |
| [DEC-027](DEC-027-factory-csrf-finding.md) Accept the SonarQube Cloud CSRF finding in the factory | none | One `java:S4502` finding on `CsrfProtection` in the `factory` service | decided |
| [DEC-028](DEC-028-factory-secret-scan-false-positive.md) Secret scan finding on the GitHub stand-in of the factory's tests | none | One Gitleaks `private-key` false positive in test support of the `factory` service | decided |
| [DEC-029](DEC-029-factory-hosting.md) Hosting the factory beyond the developer's machine | none | A hosted environment for `factory` and `sandbox-runner`: machines, reach and delivery: deferred, the factory stays on the developer's machine | decided |
| [DEC-030](DEC-030-etl-data-and-ai.md) Data serving, AI and retention choices of the ETL service | STC-019, PC-024, PAT-015, PC-035 | New `etl` service (PRD-021 to PRD-030): API store, vector store, embedding model, answers, model serving, retention and erasure, dashboards | decided |
| [DEC-031](DEC-031-etl-approval-gaps.md) Gaps to close before the ETL PRDs are approved | STC-019, PC-024 | New `etl` service (PRD-015 to PRD-030): volume limits on one machine, first model, warehouse retention, document readers, repeatable training sets | decided |
| [DEC-032](DEC-032-etl-platform.md) Platform choices of the ETL service | STC-008, PC-009, PC-014 | New `etl` service (PRD-015 to PRD-023): service shape, Java version, accounts, payload format, framework tables, alert notifications, first sources | decided |
| [DEC-033](DEC-033-etl-implementation-choices.md) Choices made while implementing PRD-015 to PRD-030, for review | none | `etl`: what the PRDs leave open, decided by Claude under the owner's instruction | decided |
| [DEC-034](DEC-034-etl-secret-scan-false-positives.md) Secret scan findings on the event tests of the ETL service | none | Three fingerprints of the PRD-018 commit | pending |
| [DEC-035](DEC-035-mysql-driver-license.md) License of the MySQL driver for change data capture | none | The GPL driver in the image `etl-connect` | pending |

Statuses: `pending` awaits a user decision; `decided` records an explicit answer;
`superseded` links to a replacement; `withdrawn` explains why the choice is no
longer needed. A recommendation never changes a record to `decided`.

## When

Create a pending record when a concrete task encounters an unresolved choice. Mark it decided only after an explicit answer; withdraw it if the choice is no longer needed, or supersede it when requirements change. Existing explicit instructions count as a decision within their scope.

## How

Prepare evidence and concrete options before asking. Record the answer and its conditions before applying the dependent choice, while continuing independent work. Use the same eight sections for each record.

### Decision record template

```markdown
# DEC-NNN: Decision title

## What

Define the concrete decision being requested or recorded.

- Status: pending
- Conflict / relationship IDs: applicable PC-NNN, PAT-NNN, and/or STC-NNN (link to catalog sections)
- Opened: YYYY-MM-DD
- Decided: pending
- Decision maker: pending
- Supersedes / superseded by: none

## Why

Describe the trigger, current standards, business invariants, measurable targets,
and evidence. Separate confirmed requirements from assumptions. Explain why a
choice is needed and what work depends on it.

## Where

Identify the affected project, service, profile, operation or workflow step,
resource, schema or contract, and environment. Link affected documents and related
decisions. A scoped decision does not automatically apply elsewhere.

## When

State applicability conditions and when this decision must be revisited. For
standards, identify specification versions, requirement levels (such as MUST,
SHOULD, or MAY), authority, and measurable configuration limits. Distinguish
approved requirements from illustrative rules or proposed defaults.

## How

### Recommendation and question

Describe the concrete options, recommend one with reasons, and ask a focused
question. Identify independent work that can proceed while the answer is pending.
A recommendation is not an approved decision.

For pattern combinations, include relationship type, ordering or consistency
guarantees, composition order, and configuration constraints. Mark unverified
compatibility assumptions explicitly.

### User decision

Pending. After an explicit answer, record the selected option, rationale if
provided, conditions, and a conversation reference or faithful summary of the
instruction. Do not invent a rationale or treat silence as a decision.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A | ... | ... | ... |
| B | ... | ... | ... |

Record accepted consequences and any mitigations for the selected option.

## Anti-patterns

Identify mistakes that would undermine this decision, such as applying it outside
its scope, silently relaxing a requirement, or treating an unverified assumption
as evidence. Make these specific to the actual choice.

## Verification

Record affected documentation and implementation work, the checks required to
verify the chosen behavior, evidence obtained, and any remaining uncertainty.

For a standards exception, identify the requirement being varied, its scope,
decision authority, rationale, conditions, and review or expiry trigger. Link
verification evidence for the resulting requirement or approved exception.
Keep the original decision when a later record supersedes it.
```

## Trade-offs

Written decisions improve traceability and reuse but add upkeep. Keep each record proportional to the actual choice and group related conflict IDs only when they share a scope and resolution.

## Anti-patterns

Recording a recommendation as approved, inventing the user's rationale, turning every catalog entry into a pending decision, and overwriting a prior decision instead of preserving its history.

## Verification

Check that each index link resolves, status matches the record, conflict IDs exist, and the chosen behavior stays within the documented scope. Confirm that decided records contain an explicit user answer and that implementation evidence and exception review conditions are recorded.
