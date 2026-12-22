# DEC-014: PRD capability policies, approved PRD immutability, and sequential decision numbering

## What

Record the user's explicit instructions of 2026-12-17 for repository governance:

1. Enforce deterministic PRD capability and cross-consistency checks (`service` naming parity for
   `<service>.features.*` flags, `kbi.<service>.*` metrics and linked contracts; `password_policy`
   consistency with OpenAPI and banning `bcrypt` above 72 bytes without truncation; `audit`
   retention feasibility against `deploy/local/compose.yaml`; `external_side_effects` failure
   handling and `state_machine` completeness/recovery; `rate_limit` scope and proxy trust).
2. Deterministically forbid modifying or deleting any already-`approved` Markdown PRD
   (`scripts/check-prd.py` compares against `PRD_BASE_DIR` or Git `PRD_BASE_REF`, defaulting to
   `HEAD` locally and `origin/main` on pull requests). Changes to an approved PRD ship as a new
   superseding PRD (`supersedes: [PRD-NNN]`) unless a one-time hash-bound `prd-amendment` is
   recorded in `config/prd/amendments.json` and repeated in a decided record.
3. Number all active decision records sequentially starting at `DEC-001` with no gaps, enforced
   by `scripts/check-docs.py`.

- Status: decided
- Conflict / relationship IDs: none (governance strengthening and one-time renumbering authorized
  directly by the repository owner)
- Opened: 2026-12-17
- Decided: 2026-12-17
- Decision maker: repository owner (user)
- Supersedes / superseded by: amends the non-reuse note in
  [DEC-013](DEC-013-kept-factory-rules.md) to allow sequential renumbering

## Why

Lifting capability properties into structured YAML frontmatter checked by Conftest catches
specification gaps deterministically before approval. Making approved PRDs immutable prevents
silent post-approval drift while preserving traceability through
superseding PRDs. Gap-free numbering keeps the decision index checkable.

## Where

- `config/schemas/prd.schema.json`, `config/conftest/policy/prd.rego`, `config/prd/amendments.json`,
  `tools/prd/validate.mjs`, `scripts/check-prd.py`, `scripts/test-prd.py`, and
  `.github/workflows/standards-verification.yml`.
- `knowledge/decisions/`, `scripts/check-docs.py`, and all repository references to decision IDs.

## When

From 2026-12-17 onward for the whole repository. Revisit if a new PRD capability family needs
additional structured frontmatter rules.

## How

### User decision

On 2026-12-17 the user explicitly instructed:

1. Implement the capability and cross-consistency deterministic PRD checks.
2. Constrain approved PRDs deterministically so they cannot be modified once approved.
3. Number all decision records sequentially, increasing by one.

## Trade-offs

| Choice | Benefits | Costs and risks |
|---|---|---|
| Capability-driven PRD schema & Rego rules | Catches naming, BCrypt/length, audit retention, mail-failure, state-machine, and rate-limit gaps before approval | Slightly richer YAML frontmatter on PRDs with those capabilities |
| Immutable approved PRDs | Prevents silent post-approval scope drift; forces explicit superseding PRDs or hash-bound decided amendments | Minor typo fixes on approved PRDs require a superseding PRD or an explicit decided amendment |
| Sequential `DEC-001..DEC-NNN` numbering | Clean, gap-free decision index enforced deterministically | Renumbering changes the IDs that older references use |

## Anti-patterns

- Editing an approved PRD in place instead of authoring a superseding PRD (`supersedes: [PRD-NNN]`).
- Adding an amendment entry to `config/prd/amendments.json` without a decided record repeating the
  exact before/after SHA-256 hashes.
- Creating a decision record that skips a number in `DEC-001..DEC-NNN`.

## Verification

- `python3 scripts/check-docs.py` and `python3 scripts/test-docs.py` verify every link,
  index row, and the sequential numbering.
- `python3 scripts/check-prd.py` and `python3 scripts/test-prd.py` verify all capability rules,
  cross-consistency checks, and approved-PRD immutability (modification, deletion, draft promotion,
  and hash-bound amendments).
- `python3 scripts/test-policies.py`, registry checks, and `python3 scripts/follow-ups.py --check`
  pass.
