# Product Requirements Documents (PRDs)

Store repository-level Markdown PRDs here as `PRD-NNN-short-slug.md` (for example,
`PRD-001-order-cancellation.md`). Service-specific PRDs may also live at `services/<name>/PRD.md`
or `services/<name>/prd/PRD-NNN-short-slug.md`.

The [AI Software Factory roadmap](ROADMAP.md) lists the milestone PRDs and their order.
The [ETL service roadmap](ROADMAP-ETL.md) does the same for PRD-015 to PRD-030.

## Authoring workflow

1. Copy [TEMPLATE.md](TEMPLATE.md) to `docs/prd/PRD-NNN-short-slug.md`.
2. Update the YAML frontmatter (`id`, `title`, `status`, `owner`, `security_impact`,
   `data_classification`, and lifecycle fields as the document moves from `draft` to `in-review`
   and `approved`).
3. Keep the nine canonical second-level sections in order, assign unique `FR-###`, `NFR-###`, and
   `AC-###` identifiers, and link every `FR-###` to at least one `AC-###`.
4. Run `python3 scripts/check-prd.py` (GitHub Actions also runs it on every pushed branch).

See [config/prd/README.md](../../config/prd/README.md) for the full list of deterministic checks.
