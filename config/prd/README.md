# Markdown PRD verification

`python3 scripts/check-prd.py` runs deterministic verification across Markdown Product Requirements
Documents (`docs/prd/PRD-*.md`, `services/*/PRD.md`, and `services/*/prd/PRD-*.md`). It runs on
every `pre-commit` hook (`scripts/verify-local.py`) and in the `Standards verification` CI workflow.

## Verification layers

1. **YAML frontmatter schema (`check-jsonschema`)** — validates frontmatter extracted by
   [validate.mjs](../../tools/prd/validate.mjs) against [prd.schema.json](../schemas/prd.schema.json),
   including owning `service`, `capabilities`, `password_policy`, `rate_limit`, `audit`,
   `external_side_effects`, `state_machine`, and `supersedes`.
2. **Governance, structure, traceability & capability policies (`conftest`)** — evaluates
   [prd.rego](../conftest/policy/prd.rego) (namespace `kbi.prd`) over the parsed PRD inventory:
   - unique PRD `id` across the repository and filename prefix match (`PRD-NNN-...`);
   - H1 heading matches `# <id>: <title>`;
   - exact canonical `## ` section order (`Overview`, `Problem Statement`, `Goals`, `Non-Goals`,
     `Functional Requirements`, `Non-Functional Requirements`, `Acceptance Criteria`,
     `Rollout and Metrics`, `Open Questions`);
   - unique `FR-###`, `NFR-###`, and `AC-###` identifiers with bidirectional FR-to-AC coverage and
     no dangling references;
   - measurable numeric targets in every `NFR-###`;
   - lifecycle gates (`in-review` and `approved` require `reviewers`, `target_release`, rollout/rollback
     safeguards, and zero `TBD`/`TODO`/`FIXME`/`???`/`TK` placeholders; `approved` also requires
     `approvers`, `approved_at`, and zero unresolved Open Questions);
   - security review gate (`security_impact: true` or `confidential`/`restricted` data requires a
     security reviewer in `reviewers`);
   - service naming parity (`<service>.features.*` flags, `kbi.<service>.*` metrics, and linked
     `services/<service>/...` contracts match `frontmatter.service`, [DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md));
   - password policy & OpenAPI parity (`max_length > 72` without truncation bans `bcrypt`; OpenAPI
     `minLength`/`maxLength` match `password_policy`);
   - audit retention feasibility (`ecs-only` with `retention_days > 0` fails when
     `deploy/local/compose.yaml` has no log platform);
   - external side-effect failure handling & state-machine completeness (no dead-end non-terminal
     states, `compensate-503` requires OpenAPI `503`, `email-verification` requires SMTP failure
     handling plus a `recovery: true` transition or tracked `accept-202-with-followup`);
   - rate-limit completeness (`rate-limiting` capability or OpenAPI `429` requires explicit `scope`
     and `proxy_trust`);
   - linked `related_decisions` exist under `knowledge/decisions/` and linked `contracts` exist in
     the repository.
3. **Approved PRD immutability ([DEC-014](../../knowledge/decisions/DEC-014-prd-immutability-and-decision-renumbering.md))** —
   compares real PRDs against `PRD_BASE_DIR` or Git `PRD_BASE_REF` (default `HEAD` locally,
   `origin/main` on pull requests). Once a PRD is committed with `status: approved`, any edit or
   deletion fails unless authorized by an exact SHA-256 transition in [amendments.json](amendments.json)
   repeated inside a decided record's `prd-amendment` block. Author a new PRD with
   `supersedes: [PRD-NNN]` instead of editing an approved PRD.
4. **Markdown formatting (`markdownlint-cli2`)** — enforces [.markdownlint-cli2.jsonc](.markdownlint-cli2.jsonc).
5. **Prose precision, RFC 2119 modals & glossary (`vale`)** — enforces [.vale.ini](.vale.ini) and
   the custom rules under [styles/PRD](styles/PRD/Ambiguity.yml) (`Ambiguity`, `WeakModals`,
   `RFC2119`, `Glossary`).
6. **Spellchecking (`cspell`)** — enforces [cspell.json](cspell.json) with the domain dictionary
   [dictionary.txt](dictionary.txt).
7. **Link & anchor integrity (`lychee`)** — enforces [lychee.toml](lychee.toml) offline by default
   (relative files and `#anchor` fragments). Pass `--online` to also check external URLs on demand.
8. **Embedded specs & diagrams** — validates:
   - fenced `gherkin` blocks with `@cucumber/gherkin`;
   - fenced `mermaid` blocks with `mermaid.parse()`;
   - fenced `openapi` / `asyncapi` blocks and frontmatter `contracts` paths with Spectral
     ([ruleset.yaml](../spectral/ruleset.yaml)).

## Usage

```sh
python3 scripts/check-prd.py                     # check all discovered PRDs, immutability, and TEMPLATE.md
python3 scripts/check-prd.py docs/prd/PRD-001.md # check specific file(s)
python3 scripts/check-prd.py --base-ref main     # compare approved PRD immutability against a Git ref
python3 scripts/check-prd.py --online            # include external URL checks in Lychee
python3 scripts/test-prd.py                      # run the PRD verifier self-test
```

Use [docs/prd/TEMPLATE.md](../../docs/prd/TEMPLATE.md) as the starting point for a new PRD.
