# DEC-025: Choices made while implementing PRD-003 to PRD-014, for review

## What

The choices that the PRDs and their decisions leave open and that Claude made while implementing
them. The owner asked for the recommended option to be taken and recorded for review afterwards, so
each entry is in force until the owner changes it.

- Status: decided
- Conflict / relationship IDs: none unless an entry names one
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: Claude, under the repository owner's instruction of 2026-12-22 below; **awaiting the
  owner's review**
- Supersedes / superseded by: none

## Why

The repository asks for the owner's decision before an unresolved choice is implemented. The owner
instructed on 2026-12-22: "Implement for all prds. Once each prd implementation is done, commit and
push. Go ahead with your suggestions then record for my review afterward".

The instruction covers choices of design and scope. It does not cover spending, publishing outside
this repository, using an account or credential, or deleting anything that is not the session's own.

## Where

`services/factory` and whatever each entry names.

## When

One section per PRD, added with its implementation. Review any entry at any time; a changed choice
gets a new record that names the entry it replaces.

## How

Each entry gives the choice and what else was possible.

### PRD-003: run orchestrator and job queue

| ID | Choice | Alternatives |
|---|---|---|
| 003-1 | The steps are stubs that pass: checking a submission leads to approval, delivery completes the run. An agent's claim and submission exist as use cases without endpoints until PRD-004 and PRD-005 | A debugging endpoint that fires any event |
| 003-2 | `POST .../runs/{run}/approval` asks only for the `APPROVER` role until PRD-006 adds the passkey confirmation; the feature is off by default | No approval endpoint until PRD-006, leaving PRD-003 AC-001 untested over HTTP |
| 003-3 | Developers start runs; developers and administrators stop them; approvers approve; members read | Administrators only for stopping |
| 003-4 | A failed attempt of a step is an error, a worker that stopped responding, or work sent back to the agent; a person's rejection is none | Count only errors and dead workers |
| 003-5 | Lease 60 s renewed every 15 s for at most 20 minutes of one step, idle poll 1 s, retry after 2 s; `factory.runs.worker` turns the worker off on an instance | A database-side lock held for the whole step |
| 003-6 | A job is taken by one conditional update and ended only with the lease token of that claim | `SELECT ... FOR UPDATE SKIP LOCKED` |
| 003-7 | The job retries are declared as the Retry pattern, whose registry entry becomes a manual review | Leave the pattern undeclared |

## Trade-offs

Going on without asking finishes the milestones sooner; a choice the owner rejects later has to be
reworked, possibly after later milestones built on it.

## Anti-patterns

- Reading an entry as the owner's own decision before they have reviewed it.
- Using this record to cover an action outside its instruction, such as publishing or spending.

## Verification

Each PRD's implementation tests the behavior its entries describe. The owner reviews the entries.
