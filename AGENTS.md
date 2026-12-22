# Required workflow for code changes

These instructions apply to all agents creating, modifying, moving, or generating
code in this repository, including tests, scripts, and build configuration.

1. Before editing, read the applicable `AGENTS.md` files, the affected code and
   build configuration, and the relevant documents under `knowledge/`. Code
   changes apply the knowledge even when no knowledge Markdown file changes.
   For application code, always read the
   [code architecture](knowledge/architecture/01-code-architecture.md),
   [application architecture](knowledge/architecture/02-application-architecture.md),
   [coding standards](knowledge/standards/01-coding-standards.md),
   [architecture standards](knowledge/standards/02-architecture-standards.md), and
   [testing standards](knowledge/standards/08-testing-standards.md), plus the
   principles, patterns, and standards relevant to the changed behavior.
2. Identify the affected service, responsibility, source location, dependencies,
   and applicable requirements before implementation. Follow the conflict workflow
   below for unresolved choices. Catalog examples do not make every listed
   pattern, tool, or standard mandatory.
3. Put applications under `services/<application-name>/`. Follow
   [services instructions](services/AGENTS.md) and the canonical
   [source structure](knowledge/architecture/01-code-architecture.md#source-structure).
   Repository tooling outside `services/` follows its own responsibility and
   applicable standards; it does not need application packages.
4. Implement within the selected boundaries. Do not silently bypass standards,
   relax checks, suppress findings, or change the documented architecture to
   accommodate a shortcut. A needed exception follows the scoped decision
   workflow below. Additional service instructions must preserve these rules
   unless an explicit, applicable user decision authorizes an exception.
5. Before declaring code work complete, review the diff against applicable
   knowledge and source boundaries, run the affected build and relevant tests,
   and run `./scripts/check-structure.sh` and `./scripts/check-architecture.sh`
   for production Java changes. Changes to
   PMD configuration or its runner also require `python3 scripts/test-pmd.py`.
   Changes to ArchUnit rules, configuration, or its runner require
   `python3 scripts/test-architecture.py` and `./scripts/check-architecture.sh`.
   Changes to SonarQube integration or its report conversion also require
   `python3 scripts/test-sonarqube.py`. For a configured SonarQube connection,
   run `python3 scripts/check-quality.py` for production Java changes; otherwise
   run `python3 scripts/check-quality.py --prepare` and report that server
   verification remains unavailable. Preparation alone is not a quality-gate pass.
   For changes to applications, also run the principle verifiers that apply
   (listed in [services instructions](services/AGENTS.md#required-verification)).
   For changes to an architecture document or an architecture fitness function, run
   `python3 scripts/check-architecture-registry.py` and the affected self-tests
   (`scripts/test-architecture-registry.py`, `scripts/test-maven-enforcer.py`, ...),
   and update the [architecture registry](config/architecture/registry.json) and, for
   the architecture test catalog, [tests.json](config/architecture/tests.json) in the
   same change.
   For changes to a principle or a verifier, run `python3 scripts/check-principles.py`
   and the verifier's `scripts/test-*.py`, and update the
   [principle registry](config/principles/registry.json) in the same change.
   For changes to a standards document or a standards check, run
   `python3 scripts/check-standards-registry.py` and the affected self-tests
   (`scripts/test-standards-registry.py`, `scripts/test-docs.py`,
   `scripts/test-null-safety.py`, ...), and update the
   [standards registry](config/standards/registry.json) in the same change, and, for the
   integration test catalog, [integration-tests.json](config/standards/integration-tests.json),
   and for the security gate catalog, [security-gates.json](config/standards/security-gates.json).
   Changes to the integration test evidence gate also require
   `python3 scripts/test-integration-tests.py`. Changes to the dependency or license gate
   require `python3 scripts/test-dependencies.py`; changes to Semgrep rules require
   `python3 scripts/test-semgrep.py`; changes to the SQL check require
   `python3 scripts/test-sql.py`; changes to Spectral rules or functions require
   `python3 scripts/test-api.py`; changes to the ASVS matrix require
   `python3 scripts/check-standards-registry.py`.
   For changes to a pattern document, the pattern relationships, or a pattern check, run
   `python3 scripts/check-pattern-registry.py` and the affected self-tests
   (`scripts/test-pattern-registry.py`, `scripts/test-architecture.py`,
   `scripts/test-policies.py`, `scripts/test-semgrep.py`, ...), and update the
   [pattern registry](config/patterns/registry.json) in the same change.
   For changes to Markdown documentation, run `python3 scripts/check-docs.py`
   (links, knowledge structure, decision records). Commit subjects follow
   [Conventional Commits](config/commits/README.md).
   After changing any registry, regenerate the
   [verification follow-ups](knowledge/follow-ups/01-verification-follow-ups.md) with
   `python3 scripts/follow-ups.py`; CI fails when the record is out of date.
   Fix introduced violations; report unavailable or failing checks accurately.
   Install the Git hooks once per clone with `./scripts/install-hooks.sh`
   ([DEC-009](knowledge/decisions/DEC-009-local-verification-hooks.md)). They run these checks
   for the staged paths on each commit. Do not bypass them with `--no-verify`, and do not treat a
   passing hook as a substitute for the checks this step requires. To verify a finished change,
   stage it and run `python3 scripts/verify-local.py pre-commit`: it runs the checks the hook
   would run, and a commit of exactly that content within six hours reuses the passing result
   instead of running them again.
   While [config/verification/mode.json](config/verification/mode.json) says `"warn"`
   ([DEC-012](knowledge/decisions/DEC-012-verification-warning-mode.md)), the hooks, CI and local
   delivery report a failed check as a warning and go on; no history of results is kept. A warning is
   not a passed check: fix it, or report it in the handoff. The secret scan only warns too; never
   commit a secret.
6. In the handoff, identify the applicable knowledge and affected boundaries,
   summarize verification results, and reference any scoped decision or remaining
   limitation. A skipped or unrun check is not evidence of compliance, and neither is a
   warning.

# Working with engineering principles, patterns, and standards

When a task applies or changes the knowledge in this repository:

1. Read the relevant principle, pattern, standard, and architecture documents,
   then check [principle conflicts](knowledge/principles/12-principle-conflicts.md),
   [pattern compatibility](knowledge/patterns/12-pattern-conflicts.md), and
   [standards conflicts](knowledge/standards/13-standard-conflicts.md) as applicable.
   Evaluate combinations at the operation, resource, workflow step, schema,
   contract, service profile, or other concrete scope where they interact.
2. Identify conflicts that actually affect the task. Read existing records in
   [knowledge/decisions](knowledge/decisions/README.md) and the user's instructions
   before asking anything. Reuse a decision only within its recorded scope.
3. If a relevant trade-off is unresolved, create or update a pending decision
   record with the conflict IDs, affected scope, requirements, concrete options,
   consequences, recommendation, and a focused question for the user. For pattern
   choices, include the relationship type, composition order, and required
   constraints where relevant. For standards, include specification versions,
   requirement levels, applicability, authority, and measurable configuration
   constraints. Complete independent investigation and preparation so the options
   are reviewable.
4. Ask the user for that decision before implementing the dependent choice.
   Explain the trade-off and reference the pending record. Group closely related
   choices; do not ask about every catalog entry or ordinary implementation details.
   Continue work that does not depend on the answer.
5. Record the user's answer, rationale, scope, and any conditions before applying
   it. Existing explicit instructions count as a decision; do not ask again.
   Silence, elapsed time, and recommendations are not decisions.
6. Add newly discovered conflicts to the relevant catalog using a new stable ID
   (`PC-NNN` for principles; `PAT-NNN` for pattern relationships; `STC-NNN` for
   standards relationships). Preserve
   existing IDs and decision history. If requirements change, record which prior
   decision is superseded and why.

The catalogs describe potential tensions, not universal contradictions. Their
questions and the linked conversations' recommendations do not establish approved
priorities. Keep existing standards in effect while a proposed exception is
pending. If they cannot all be satisfied for the task, surface the conflict rather
than silently choosing a winner or weakening a required guarantee.

Complementary combinations do not automatically require a user decision or make
either pattern mandatory. Conditional combinations need their constraints checked;
apparently redundant layers need their responsibilities distinguished. Ask only
when an unresolved choice affects the task. A missing catalog entry is not proof
of compatibility, and recording a relationship does not implement a validator.

The same scope checks apply to standards: distinguish alternatives, constraints,
dependencies, complementary requirements, superseded specifications, and
overlapping checks. Catalog examples, proposed priorities, and sample `MUST`
rules do not adopt every listed tool or requirement. Preserve existing decisions
and standards; ask only about relevant unresolved choices. For an approved
exception, record the affected requirement, scope, rationale, conditions, and
review or expiry trigger in the decision record.

# Knowledge document structure

Use these eight second-level sections, in order, for Markdown files under
`knowledge/`, including catalogs, indexes, and decision records:

1. `What` — definition.
2. `Why` — problem being solved.
3. `Where` — location within the system.
4. `When` — applicable scenarios.
5. `How` — implementation.
6. `Trade-offs` — advantages and disadvantages.
7. `Anti-patterns` — common mistakes.
8. `Verification` — how to verify correctness.

Keep the document title and use deeper headings for topic-specific subsections.
Preserve stable conflict IDs, source references, examples, and linked subsection
anchors when restructuring content. Verification guidance describes checks to
perform; it does not claim those checks have already passed.
