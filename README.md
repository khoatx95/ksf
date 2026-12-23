# kbi-software-factory

Engineering knowledge for the software factory.

Applications live in [services/](services/README.md). Run
`./scripts/check-structure.sh` to check production Java with
[PMD structural responsibility rules](config/pmd/README.md).
Run `./scripts/check-architecture.sh` for
[ArchUnit architectural responsibility verification](config/archunit/README.md).
Run `python3 scripts/check-quality.py` for
[centralized SonarQube quality verification](config/sonarqube/README.md), including
PMD/ArchUnit findings and the server Quality Gate. The guide covers server
initialization, connection settings, and application registration.

[Principle verification](knowledge/principles/13-principle-verification.md) maps every
engineering principle to its deterministic verifiers, enforcement state and remaining
manual scope ([registry](config/principles/registry.json), `python3 scripts/check-principles.py`).
The verifiers adopted in [DEC-001](knowledge/decisions/DEC-001-principle-verification-tooling.md)
run in the `Principle verification` CI workflow:

- Checkstyle and google-java-format
- Semgrep
- Gitleaks
- Trivy (CRITICAL or HIGH with a fix, and forbidden licenses, fail; DEC-002, DEC-008)
- Spectral, openapi-diff and @asyncapi/diff (breaking changes fail, DEC-002, DEC-003)
- Conftest and JSON Schema
- JaCoCo and PIT (report-only)
- k6
- PMD principle rules and CPD
- ArchUnit code-principle rules

Tool versions are pinned in [config/tools](config/tools/README.md).

[Architecture verification](knowledge/architecture/05-architecture-verification.md) maps
every constraint in the architecture knowledge to a fitness function or a documented
manual review ([registry](config/architecture/registry.json),
`python3 scripts/check-architecture-registry.py`). The checks adopted in
[DEC-003](knowledge/decisions/DEC-003-architecture-fitness-functions.md) are:

- ArchUnit hexagonal rules with stable `ARCH-*` IDs, including no package cycles;
- the declared architecture in `architecture.json`, checked against adapters and
  contracts;
- AsyncAPI event contracts;
- Maven builds with the shared Enforcer rules.

The [architecture test catalog](knowledge/architecture/06-architecture-tests.md) gives
98 rules stable IDs (`ARCH-LAYER-001`, ...) and maps each to its check
([tests.json](config/architecture/tests.json)). The checks adopted in
[DEC-006](knowledge/decisions/DEC-006-architecture-tests.md) add ArchUnit rules for
component placement, naming, wiring and transaction boundaries, a ban on obsolete
libraries, and no circular bean references.

[Standards verification](knowledge/standards/14-standards-verification.md) maps every
engineering standard to the checks that enforce it, or to why it is not yet verified
([registry](config/standards/registry.json),
`python3 scripts/check-standards-registry.py`). The checks adopted in
[DEC-004](knowledge/decisions/DEC-004-standards-enforcement.md) run in the
`Standards verification` CI workflow and the existing ones:

- Markdown links, knowledge document structure and decision records
  (`python3 scripts/check-docs.py`);
- Markdown Product Requirements Documents (`python3 scripts/check-prd.py`,
  [guide](config/prd/README.md), [template](docs/prd/TEMPLATE.md)): YAML frontmatter JSON Schema,
  Conftest lifecycle/traceability/security policies, markdownlint-cli2, Vale, cspell, Lychee,
  Gherkin, Mermaid, and Spectral contract checks;
- Conventional Commits for new commits ([guide](config/commits/README.md));
- Error Prone and NullAway in every service build, with `@NullMarked` packages
  ([Maven guide](config/maven/README.md));
- `*Test` and `*IT` test class names, and no Hibernate schema changes (Conftest);
- PMD exception-handling rules;
- SQLFluff and schema conventions of service migrations: snake_case names, constraint
  prefixes, audit columns and a comment on every table and column (`./scripts/check-sql.sh`,
  [guide](config/sql/README.md));
- the OWASP ASVS 5.0.0 Level 2 requirement matrix ([asvs.json](config/standards/asvs.json)).

The decisions that followed the first service
([DEC-013](knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11) also require, through
policies, ArchUnit and Spectral: Actuator health and ECS logs in every service, the Spring
Boot BOM as parent, the default transaction propagation only, no embedded test databases,
bounded queries and cursor pagination, idempotency declarations for POSTs, no `@Profile`,
and a lock timeout on every pessimistic lock.

[Pattern verification](knowledge/patterns/13-pattern-verification.md) maps every
engineering pattern to its checks, or to why it is not yet verified
([registry](config/patterns/registry.json),
`python3 scripts/check-pattern-registry.py`). The checks adopted in
[DEC-005](knowledge/decisions/DEC-005-pattern-enforcement.md):

- ArchUnit `PATTERN-*` rules: persistence only in outbound adapters, an implementation
  for every port, and no mutable fields in Spring singleton beans;
- unmapped MapStruct target fields fail compilation (Conftest and Semgrep);
- each service declares its patterns in `architecture.json`, and combinations that the
  [pattern conflicts catalog](knowledge/patterns/12-pattern-conflicts.md) says need a
  decision must cite a decided record.

[Integration tests](knowledge/standards/15-integration-tests.md) turn a catalog of 181
integration test rules into a pull-request gate
([DEC-007](knowledge/decisions/DEC-007-integration-tests.md), `Integration verification`
CI workflow):

- each service declares its capabilities in `integration-tests.json`, and Conftest fails
  when the build or code shows an undeclared one;
- every rule the capabilities require needs an `*IT` test tagged with the rule ID that ran
  and passed in the Failsafe reports (`python3 scripts/check-integration-tests.py`);
- Failsafe must run and skip nothing; integration tests use the real internal beans,
  pinned container images, Awaitility instead of `Thread.sleep`, and no test-managed
  transaction for commit and rollback rules.

[Security quality gates](knowledge/standards/16-security-gates.md) map 20 security gates
and 78 checklist rules to deterministic checks
([DEC-008](knowledge/decisions/DEC-008-security-quality-gates.md)):

- behavioral rules (authentication, authorization, input validation, data protection,
  configuration, tenant isolation, auditing, abuse limits) use the integration test
  evidence gate, required by capability; token validation tests use real signed tokens;
- Semgrep blocks injection, unsafe deserialization, fixed keys, weak algorithms and
  password encoders, disabled TLS validation, default credentials, exposed Actuator
  endpoints and stack traces, and ignores inline `nosemgrep` comments;
- ArchUnit keeps JWT, cryptography, password encoders, environment access and security
  context changes in approved packages;
- Trivy blocks CRITICAL and HIGH vulnerabilities that have a fix, and dependencies whose
  only licenses are forbidden;
- container, infrastructure, DAST, supply chain and regression gates wait for a
  deployment, a release or the first security fix.

Checks that cannot apply yet, and what each one is waiting for, are listed in the
[verification follow-ups](knowledge/follow-ups/01-verification-follow-ups.md), generated
from the six registries (`python3 scripts/follow-ups.py`).

Services are delivered locally with `python3 scripts/deliver-local.py <service>`: an image built
once, checked, signed and deployed by digest to Docker Compose ([local delivery](deploy/local/README.md),
[DEC-013](knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K24).

Verification runs locally in Git hooks
([DEC-009](knowledge/decisions/DEC-009-local-verification-hooks.md)). Install them once per
clone with `./scripts/install-hooks.sh`:

- `pre-commit` runs every check the staged paths select, in two tiers:
  - fast: docs, Markdown PRDs, registries, staged secrets, style, PMD, Semgrep, policies, SQL, API and the
    affected self-tests;
  - slow, only after the fast tier passes: integration evidence, SBOM, ArchUnit, Trivy, test
    quality, duplication and SonarQube (preparation only without a connection). When several of
    them would each build a service and run its tests, the hook builds and tests each service
    once and they reuse that build.
  - a run in which every check passed for exactly the same staged content, with a clean working
    tree, is not repeated within six hours; a run with a warning is. Run `python3 scripts/verify-local.py pre-commit` before committing,
    and the commit reuses its result.
- `commit-msg` checks Conventional Commits.
- Nothing runs on push.

`python3 scripts/verify-local.py pre-commit --all` runs every check by hand, and `--list PATH...`
shows which checks the paths select. The GitHub workflows run on pull requests and pushes to `main`, and by hand
(`workflow_dispatch`) on any branch.

The [hexagonal source structure](knowledge/architecture/01-code-architecture.md#source-structure)
defines package responsibilities and dependency rules. Agents must follow the
[coding workflow](AGENTS.md) and [application instructions](services/AGENTS.md)
when writing code, including relevant knowledge review and verification.

- [Principles](knowledge/principles/01-fundamental-engineering-principles.md)
- [Principle verification](knowledge/principles/13-principle-verification.md)
- [Architecture](knowledge/architecture/01-code-architecture.md)
- [Architecture tests](knowledge/architecture/06-architecture-tests.md)
- [Integration tests](knowledge/standards/15-integration-tests.md)
- [Security quality gates](knowledge/standards/16-security-gates.md)
- [Patterns](knowledge/patterns/11-software-factory-pattern-catalog.md)
- [Pattern verification](knowledge/patterns/13-pattern-verification.md)
- [Standards](knowledge/standards/README.md)
- [Standards verification](knowledge/standards/14-standards-verification.md)
- [Principle conflicts and decision questions](knowledge/principles/12-principle-conflicts.md)
- [Pattern conflicts and compatibility decisions](knowledge/patterns/12-pattern-conflicts.md)
- [Standards conflicts and compatibility decisions](knowledge/standards/13-standard-conflicts.md)
- [Engineering decision records](knowledge/decisions/README.md)

When principles, patterns, or standards compete in a concrete task, record the
trade-off and ask the user for the related decision. Reuse existing decisions
within their recorded scope.
