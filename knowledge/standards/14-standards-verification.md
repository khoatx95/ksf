# 14. Standards verification

## What

Standards verification connects each engineering standard in documents
[01](01-coding-standards.md) to [12](12-documentation-standards.md) to the evidence
that it holds. Where no check can produce that evidence yet, the standard records why:
a missing decision, a trigger such as the first database, or a manual review.

The machine-readable [standards registry](../../config/standards/registry.json) holds
one entry per row of the standards tables. Its IDs (`STD-CODE-01` to `STD-DOC-09`)
follow the catalog the user supplied ("Spring Boot Backend Standards — Deterministic
Enforcement Catalog"). Each entry records:

- the knowledge row it comes from;
- the catalog's coverage class, gates, rule and candidate tools;
- its state and the checks that enforce it;
- what remains unverified, the manual review that covers it, or when it starts to
  apply.

The checks were adopted in
[DEC-004](../decisions/DEC-004-standards-enforcement.md) and the earlier decisions it
builds on.

## Why

A catalog of tools does not show which standards are checked, which are only partly
checked, and which cannot be checked until services run. The catalog's own policy
forbids turning a partial check into a claim of complete compliance, and asks to keep
passed, failed, not-applicable and not-verified results apart. The registry makes that
distinction explicit per standard, and its validator fails when the knowledge and the
registry drift apart.

## Where

| Artifact | Purpose |
|---|---|
| [config/standards/registry.json](../../config/standards/registry.json) | Standard to verification mapping |
| [config/schemas/standards-registry.schema.json](../../config/schemas/standards-registry.schema.json) | Registry structure |
| `scripts/check-standards-registry.py` | Registry validator; CI job `registry` in `standards-verification.yml` |
| [DEC-004](../decisions/DEC-004-standards-enforcement.md) | Adopted checks: links, test naming, Hibernate schema settings, Conventional Commits, NullAway, exception handling |
| [Verification follow-ups](../follow-ups/01-verification-follow-ups.md) | Deferred and not-yet-applicable standards, grouped by trigger |
| [config/standards/integration-tests.json](../../config/standards/integration-tests.json) | The 181 rules of the [integration test catalog](15-integration-tests.md): categories, capabilities and their detection, applicability and verification ([DEC-007](../decisions/DEC-007-integration-tests.md)) |
| [config/standards/security-gates.json](../../config/standards/security-gates.json) | The 20 gates and 78 rules of the [security gate catalog](16-security-gates.md): verifiers, states, added capabilities and applicability ([DEC-008](../decisions/DEC-008-security-quality-gates.md)) |
| [config/standards/asvs.json](../../config/standards/asvs.json) | The OWASP ASVS 5.0.0 Level 1 and 2 requirements, each checked by named rules, a manual review, a recorded gap, or not applicable ([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q12); validated by `scripts/check-standards-registry.py` |

Checks added for the standards:

| Check | Standards | Enforces |
|---|---|---|
| `python3 scripts/check-docs.py` | ARCH-07, DOC-01, DOC-02 | Relative links and anchors resolve; knowledge documents have the eight sections; decision records have a valid status that matches the index |
| `python3 scripts/check-prd.py` ([guide](../../config/prd/README.md)) | DOC-09 | Markdown PRD YAML frontmatter JSON Schema, Conftest governance/traceability/lifecycle/security policies, markdownlint-cli2, Vale, cspell, Lychee, Gherkin, Mermaid, and Spectral contracts |
| `python3 scripts/check-commits.py` ([guide](../../config/commits/README.md)) | DEP-02 | Conventional Commits 1.0.0 subject lines for new commits |
| `./scripts/check-policies.sh`: [standards.rego](../../config/conftest/policy/standards.rego) | CODE-02, CODE-06, TEST-01, TEST-09 | Error Prone and NullAway in every service build, `@NullMarked` production packages, `*Test` and `*IT` test classes |
| `./scripts/check-policies.sh`: [config.rego](../../config/conftest/policy/config.rego) | DB-03 | No Hibernate or JPA schema changes in Spring configuration |
| `./scripts/check-structure.sh`: [standards.xml](../../config/pmd/standards.xml) | CODE-07 | Exception-handling rules |
| `./scripts/check-sql.sh` ([guide](../../config/sql/README.md)) | DB-01, DB-02, DB-07, DOC-06 | SQLFluff 4.5.0 lint; snake_case names and constraint prefixes; audit columns; a comment on every table and column (DEC-013 K11 Q8, Q9) |
| `./scripts/check-api.sh`: `kbi-timestamp-format`, `kbi-pagination`, `kbi-idempotency` | API-07, API-08, API-10 | Date-time timestamps, cursor pagination with bounded `limit`, `x-idempotency` on every POST (DEC-013 K11 Q10, Q11, Q13a) |
| `./scripts/check-policies.sh`: [operations.rego](../../config/conftest/policy/operations.rego), [springsettings.rego](../../config/conftest/policy/springsettings.rego) | OBS-03, CFG-04 | Approved BOM parent, Actuator health only, ECS console logs, no profile files except `application-local` (DEC-013 K11 Q1, Q2, Q4, Q13c) |
| `./scripts/check-policies.sh`: [integration.rego](../../config/conftest/policy/integration.rego) | TEST-02, TEST-10 | Declared capabilities, Failsafe goals without skipping, rule tags on `*IT` classes, no test-managed transaction for commit and rollback rules, no mocked own beans, pinned container images, no `Thread.sleep` in `*IT` classes |
| `python3 scripts/check-integration-tests.py` | TEST-02, TEST-07, STD-SEC-03, 05, 07, 09, 10, 11 | Each integration and security rule a service's capabilities require has a tagged `*IT` test that ran and passed in the Failsafe reports; CI workflow `integration-verification.yml` |
| `./scripts/check-semgrep.sh`: [java-security.yaml](../../config/semgrep/rules/java-security.yaml), [config-security.yaml](../../config/semgrep/rules/config-security.yaml) | STD-SEC-02, 06, 09, TEST-07 | Injection, unsafe deserialization, fixed keys, weak algorithms and password encoders, disabled TLS validation, default credentials, exposed Actuator endpoints and stack traces (DEC-008 Q4) |
| `./scripts/check-dependencies.sh` ([gate](../../config/trivy/README.md)) | STD-SEC-02 | CRITICAL and HIGH vulnerabilities with a fix (DEC-008 Q6); packages with only forbidden licenses (Q7) |
| `./scripts/check-architecture.sh`: `ARCH-SECURITY-COMPONENTS` | STD-SEC-08, 09 | JWT, cryptography, password encoders, environment access and security context changes only in approved packages (DEC-008 Q5) |
| Each service build with [NullAway](../../config/maven/README.md#null-safety-error-prone-and-nullaway) | CODE-06 | Possible null dereferences fail compilation |

The other enforced standards reuse earlier checks:

- Checkstyle and google-java-format;
- PMD, SonarQube and Semgrep;
- Gitleaks and Trivy;
- Spectral, openapi-diff and @asyncapi/diff;
- ArchUnit and the Maven Enforcer;
- JaCoCo and PIT, report-only.

## When

Consult the registry when changing a standards document, adding or changing a check,
or judging what evidence a change has. Update it in the same change. The validator
fails when a row of a standards table has no entry. When a trigger arrives, follow the
[verification follow-ups](../follow-ups/01-verification-follow-ups.md).

## How

### States

| State | Meaning | Validator rule |
|---|---|---|
| `enforced` | At least one check fails CI on a violation | Needs a gating verifier whose check runs in a workflow |
| `report-only` | A check runs and reports, but does not fail | Has verifiers; none gates |
| `not-yet-applicable` | Needs a service, database, broker, deployment or load environment | Needs `applicableWhen` and a `trigger`; no verifiers |
| `deferred` | Needs a convention or tool decision | Needs `unverified` and a `trigger`; no verifiers |
| `manual` | Judgment only | Needs `manualReview`; no verifiers |

An `enforced` entry may still be partial. The catalog's coverage class (`direct`,
`partial`, `measurement`) is kept. `manualReview` and `unverified` say what the checks
do not establish, for example whether names express domain meaning, or whether
problem-details responses are correct at run time.

### CI and local hooks

The workflows run on pull requests and pushes to `main`, and by hand on any branch.
Other branches are verified by the local Git hooks
([DEC-009](../decisions/DEC-009-local-verification-hooks.md)), which run the same checks:
`pre-commit` runs every check the staged paths select, the slow ones only after the fast ones
pass, and `commit-msg` checks Conventional Commits. Nothing runs on push. The slow checks reuse
one build per service, and every report they read must come from that build.

A hook can be skipped with `--no-verify` and is not installed by cloning, so `enforced`
keeps meaning "fails CI". Hook verifiers (`git-hooks`) never gate. `scripts/test-hooks.py`
fails when CI runs a check that no hook stage runs.

### Coverage

Every row of the standards table in the How section of documents 01–12 is cited by
exactly one entry. The entry's group (`CODE`, `ARCH`, `API`, `SEC`, `DB`, `MSG`, `OBS`,
`TEST`, `REL`, `CFG`, `DEP`, `DOC`) must match the document.

### Integration test catalog

`STD-TEST-02` (integration testing conventions) is detailed by the
[integration test catalog](15-integration-tests.md). Its rules live in
`config/standards/integration-tests.json` rather than in `registry.json`, because a rule
applies per service, through the capabilities the service declares. The validator checks
that the document and the catalog list the same categories, tools, capabilities and
rules, with the same applicability, and checks each rule's state and verifiers like a
standard's.

### Security gate catalog

The [security gate catalog](16-security-gates.md) details the security standards
(`STD-SEC-*`) and `STD-TEST-07`. Its gates and rules live in
`config/standards/security-gates.json`. Behavioral rules use the integration test
capabilities and evidence gate; static rules are Semgrep and ArchUnit rules. The validator
checks that the document and the registry list the same gates, capabilities and rules with
the same applicability and equivalent rules, that test rules are checked by the evidence gate
and static ones are not, and each gate's and rule's state and verifiers.

### Changing the registry

1. Change the standard in its document and the registry entry together.
2. A new check, threshold, convention or tool that no recorded decision covers goes
   through the [decision workflow](../decisions/README.md). Do not mark a standard
   `enforced` by inventing a rule.
3. Run `python3 scripts/check-standards-registry.py`. If the validator changed, also
   run `python3 scripts/test-standards-registry.py`. Then regenerate the follow-ups
   with `python3 scripts/follow-ups.py`.

## Trade-offs

Executable checks give repeatable evidence on every change. Each one adds
configuration and fixtures to maintain, and a passing check covers only the rule it
encodes. Most of the catalog needs running services, so the registry shows many
entries as not yet applicable. That is accurate, not a gap to hide by marking
partial checks complete.

## Anti-patterns

- Marking a standard `enforced` because a related check exists, without recording what
  remains.
- Treating passing fixtures as evidence about services that do not exist yet.
- Adopting every catalog tool, or two tools for the same rule.
- Adding a standards table row without a registry entry, or the reverse.
- Treating `deferred` as approval to skip a standard.

## Verification

- Run `python3 scripts/check-standards-registry.py`. It checks:
  - that every standards row is covered exactly once;
  - that IDs, coverage classes and gates are valid;
  - that each state matches its verifiers;
  - that every rule exists in its tool's configuration, and every gating check runs in
    CI.
- `python3 scripts/test-standards-registry.py` shows that the validator detects each
  kind of drift, including drift between the integration test and security gate catalogs
  and their documents.
- `python3 scripts/test-integration-tests.py` shows that the evidence gate passes on
  passing tagged tests and fails on missing, unexecuted, failed, erroring and skipped ones,
  including in a real Spring Boot Failsafe build, and that security rules follow their
  capabilities, equivalent rules and expiring waivers.
- Each new check's self-test shows that it fails on a violating fixture and passes on
  a clean one:
  - `test-docs`, `test-prd` and `test-commits`;
  - `test-policies`, `test-null-safety` and `test-pmd`;
  - `test-semgrep` and `test-dependencies` for the security rules and thresholds.

  These results say nothing about services until services exist under `services/`.
