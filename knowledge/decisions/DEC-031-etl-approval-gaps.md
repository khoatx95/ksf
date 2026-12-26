# DEC-031: Gaps to close before the ETL PRDs are approved

## What

Choices that [PRD-015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md) to
[PRD-030](../../docs/prd/PRD-030-etl-rag-serving.md) left open, found when they were read for approval.

- Status: decided
- Conflict / relationship IDs: [STC-019](../standards/13-standard-conflicts.md#how) (retention and erasure),
  [PC-024](../principles/12-principle-conflicts.md#how) (retention and minimization)
- Opened: 2026-12-26
- Decided: 2026-12-26
- Decision maker: repository owner
- Supersedes / superseded by: none; adds to [DEC-032](DEC-032-etl-platform.md) and
  [DEC-030](DEC-030-etl-data-and-ai.md)

## Why

An approved PRD cannot be edited after it is committed, only superseded
([DEC-014](DEC-014-prd-immutability-and-decision-renumbering.md)). These gaps are cheaper to close before:

- the only environment is one machine with 8 GB of memory, while the PRDs set volume and response time limits
  for Kafka, Spark, PostgreSQL, MLflow and Metabase;
- PRD-027 and PRD-028 leave training to existing platforms, and none exists, so there is no model to serve;
- DEC-030 Q6 gives no retention period for the `raw` schema of the warehouse (PRD-022);
- PRD-029 FR-004 refuses documents without access rights, and public GitHub issues have none;
- PRD-027 FR-003 requires that a training set can be built again, while table versions are restorable for
  7 days only (PRD-021 NFR-003) and erasure removes rows.

## Where

The `etl` service: its load tests, warehouse, feature store, model serving and vector store.

## When

Before the affected PRDs are approved: Q1 affects all of them, Q2 PRD-028, Q3 PRD-022 and PRD-023, Q4
PRD-029 and PRD-030, Q5 PRD-027.

## How

### Recommendation and question

- **Q1. Volume limits on one machine:** keep the limits, start only the containers a milestone needs, test at
  the volume the machine sustains and report the full volume as unverified (recommended); lower the limits in
  the PRDs; or use a larger machine before the work starts.
- **Q2. First model:** a small training job inside PRD-028 (recommended); a separate PRD for training; or a
  stand-in model that only proves the serving.
- **Q3. Retention of the warehouse `raw` schema:** 30 days, as for bronze, with longer history read from gold
  tables (recommended); 3 days, as for clean topics; or until the dataset is retired.
- **Q4. Readers of the GitHub issues:** one reader group for the dataset, plus synthetic documents with other
  groups to test separation (recommended); or every person who is signed in.
- **Q5. Repeating a training set:** store each training set as its own snapshot, subject to retention and
  erasure (recommended); or promise repeatability for 7 days only.

### User decision

On 2026-12-26 the owner answered:

- **Q1:** keep the limits, start only the containers a milestone needs, and test at the volume the machine
  sustains. The full volume is reported as unverified and does not block delivery of a milestone.
- **Q2:** a small training job inside PRD-028.
- **Q3:** 30 days for the warehouse `raw` schema; longer history is read from gold tables.
- **Q4:** one reader group for the GitHub issues, plus synthetic documents with other groups.
- **Q5:** each training set is stored as its own snapshot, subject to retention and erasure.
- **Approval:** all 16 PRDs, as owner and security reviewer, once these answers are written into them. For
  PRD-025 the owner chose approval over leaving it as a draft; it is built after PRD-026 and tested with
  stand-in clients.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Keep limits, test smaller | Work can start now; the targets stay visible | Full volume stays unproven | Volume limits unverified until a larger machine exists |
| Q1 Lower limits | Every limit can be verified here | The limits describe the machine, not the need | All, at a lower level |
| Q1 Larger machine | Real measurements | Costs money; work waits | All can be verified |
| Q2 Training job in PRD-028 | A real prediction from collected data | PRD-028 grows | PRD-028 can be demonstrated |
| Q2 Separate PRD | Training gets its own requirements | One more milestone before PRD-028 | PRD-028 waits |
| Q2 Stand-in model | Least work | Predictions mean nothing | Serving proven, model value not |
| Q3 30 days | Same period as bronze; less personal data | A model that reads only `raw` loses older rows | PRD-023 FR-006 has a period to apply |
| Q3 3 days | Least personal data | A dbt failure over a long weekend loses rows from `raw` | As above |
| Q3 Until retired | Marts can always be rebuilt from `raw` | Keeps the most personal data | PC-024 at risk with real data |
| Q4 One group | Exercises the access rules with real documents | A group to maintain | PRD-029 FR-004 met |
| Q4 Everyone signed in | Nothing to maintain | The rule needs a special group for everyone | PRD-029 FR-004 met |
| Q5 Snapshot | Repeatable for as long as the snapshot is kept | Another copy to retain and erase; an erasure changes it | PRD-027 FR-003 met except after an erasure |
| Q5 7 days | No extra copy | Older models cannot be explained from their data | PRD-027 FR-003 narrowed |

## Anti-patterns

- Reporting a limit as met when it was tested at a smaller volume.
- Approving a PRD whose demonstration needs something no PRD delivers.

## Verification

- The affected PRDs state each answer before their status becomes `approved`.
- The store list of PRD-023 AC-006 includes the warehouse `raw` schema and any training set snapshots.
