# DEC-033: Choices made while implementing PRD-015 to PRD-030, for review

## What

The choices that the ETL PRDs and their decisions leave open and that Claude made while implementing
them. The owner asked for the suggested option to be taken and recorded, so each entry is in force
until the owner changes it.

- Status: decided
- Conflict / relationship IDs: none unless an entry names one
- Opened: 2026-12-26
- Decided: 2026-12-26
- Decision maker: Claude, under the repository owner's instruction of 2026-12-26 below; not yet
  reviewed by the owner
- Supersedes / superseded by: none; adds to [DEC-030](DEC-030-etl-data-and-ai.md),
  [DEC-031](DEC-031-etl-approval-gaps.md) and [DEC-032](DEC-032-etl-platform.md)

## Why

The repository asks for the owner's decision before an unresolved choice is implemented. The owner
instructed on 2026-12-26: "Implement for prd 015-030. Go ahead with your suggestion then record your
decisions. Commit and push whenever a prd implementation is done".

This instruction covers choices of design and scope. It does not cover spending, publishing outside
this repository, using an account or credential, or deleting anything that is not the session's own.

## Where

`services/etl`, its deployment under `deploy/`, and whatever each entry names.

## When

One section per PRD, added with its implementation. Review any entry at any time; a changed choice
gets a new record that names the entry it replaces.

## How

Each entry gives the choice and what else was possible.

### PRD-015: foundation and source registry

| ID | Choice | Alternatives |
|---|---|---|
| 015-1 | Plain SQL through Spring's `JdbcClient`, with no object-relational mapper: later modules mostly move sets of rows | JPA, as in `factory` |
| 015-2 | The roles administrator, operator and reader are roles of the Keycloak client `etl-api` in the realm `factory`, each including the one below it; a token without any of them gets 403 | A table of role assignments in the service; a realm of its own |
| 015-3 | Vault runs beside the service with its file storage. On this machine the unseal key and root token lie in the same volume, so that the stack restarts without a person: this protects nothing against someone who can read the volume | Unsealing by hand after each start; Vault's development mode, which forgets every credential at a restart |
| 015-4 | The service signs in to Vault with an AppRole that may only read below `secret/etl/`. People write credentials with Vault's own command line | An endpoint that takes a credential, which FR-004 forbids storing or logging |
| 015-5 | A credential read from Vault is reused for 60 seconds, at most 5 minutes by configuration | Asking Vault on every use |
| 015-6 | A host listed by its exact name may lead to a private address, as FR-005 allows for the operator's list. A host that only a wildcard covers must lead to public addresses only | Refusing every private address, which shuts out sources inside the network |
| 015-7 | Disabling a source is a new version with `enabled: false`, so a disabled source keeps its history | Deleting it; a separate state outside the versions |
| 015-8 | `GET /v1/sources/{name}/credential` tells operators whether the credential can be read, and its version, never its value | Finding out when the first job fails |
| 015-9 | The settings that only one module needs (pagination, masking) are the source's `options`: up to 40 names with text values. A name that sounds like a credential is refused | A column per setting; free JSON |
| 015-10 | The database image is PostgreSQL 17 with pgvector from the start, because changing the image under existing data later changes its operating system and text ordering | `postgres:17-alpine` until PRD-029 |

### PRD-016: batch orchestrator

| ID | Choice | Alternatives |
|---|---|---|
| 016-1 | The orchestrator is the service's own: runs, leases and schedules in its PostgreSQL tables, as `factory` runs its steps, with Spring's cron parser. **[DEC-032](DEC-032-etl-platform.md) Q5 allowed the tables of Quartz and Spring Batch; neither library is used, so that exception is unused.** The rules of the PRD (one live run per source, one catch-up run, declared states, take-over within 2 minutes, runs waiting for each other) would have needed own tables beside those of the libraries | Quartz for schedules and Spring Batch for steps, as the architecture picture shows |
| 016-2 | A run consists of numbered steps. A step may run twice after a crash, so its output must be the same both times; its result is stored once, by the worker that holds the lease | One transaction over the output and the state, which object storage and Kafka cannot join |
| 016-3 | The lease lasts 60 seconds and is renewed every 15. A stopping container hands its runs back without using up an attempt; a silent worker uses up one, so a step that kills its workers ends after 3 | Waiting for the lease at every deployment |
| 016-4 | A run keeps the version of the source or job that it began with | Using changes in the middle of a run |
| 016-5 | A job that waits for others starts when the latest run of each has completed and it has not read that run yet. While the latest run of one is queued, running, failed or stopped, it waits | Reading the last completed run although a newer one failed |
| 016-6 | A failed run cannot be restarted once the job ran again, because it could move the cursor back. Backfills can | Allowing it and comparing cursors, which only each source's module understands |
| 016-7 | A disabled job misses its times; when it is enabled again it starts at the next one. After an outage each job gets one run | A catch-up run after enabling |
| 016-8 | The job kind `PROBE` does nothing but take steps. It lets operators and the tests of the deployed image check the orchestrator without a source | Testing only with real sources |
| 016-9 | All modules still run in one container; further containers come when a module needs one, from PRD-017 on | A separate orchestrator container now |

## Trade-offs

Going on without asking finishes the milestones sooner; a choice the owner rejects later has to be
reworked, possibly after later milestones built on it.

## Anti-patterns

- Reading an entry as the owner's own decision before they have reviewed it.
- Using this record to cover an action outside its instruction, such as publishing or spending.

## Verification

Each PRD's implementation tests the behavior its entries describe. The owner has not reviewed the
entries yet.
