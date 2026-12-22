# DEC-019: Run limits, stopping and pausing of the factory

## What

How [PRD-003](../../docs/prd/PRD-003-run-orchestrator-and-job-queue.md) counts retries, who may
change its limits, and from which states a run can be stopped or paused.

- Status: decided
- Conflict / relationship IDs: none (limits and state transitions)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

- PRD-003 left open how retry limits are counted and whether a project may change them.
- Its state machine allowed stopping only a paused run, while FR-006 and AC-004 stop a run that
  still has a queued job.
- [PRD-004](../../docs/prd/PRD-004-mcp-server-and-agent-claims.md) FR-006 and
  [PRD-011](../../docs/prd/PRD-011-code-approval-and-pauses.md) FR-003 pause a run from states that
  had no transition to `PAUSED`.
- An approved PRD cannot be edited in place
  ([DEC-014](DEC-014-prd-immutability-and-decision-renumbering.md)).

## Where

The run state machine and job queue of `services/factory`.

## When

From PRD-003. Revisit the limits when real pipeline steps show that a run can fail at many
different steps without pausing, or when a project needs limits of its own.

## How

### Recommendation and question

**Q1. How are retry limits counted?**

- A (recommended): per step of a run.
- B: per step, with a cap of 10 failed attempts per run.
- C: one budget per run.

**Q2. May a project change the limits?**

- A (recommended): no; only an operator, in the service configuration.
- B: a project may set stricter limits.
- C: a project may raise or lower them up to operator maximums.

**Q3. From which states can a run be stopped?**

- A (recommended): every unfinished state.
- B: only `PAUSED`, rewording FR-006 and AC-004.

**Q4. Does PRD-003 declare the pauses that later milestones need?**

- A (recommended): yes, from `AGENT_WORKING` and `WAITING_FOR_APPROVAL`.
- B: no; PRD-004 and PRD-011 extend the state machine.

### User decision

On 2026-12-22 the user chose A for Q1 to Q4, then PRD-003 was approved as the user instructed:

- Each step of a run gets 3 attempts. A run has no overall retry cap.
- A project may have 5 active runs. Only an operator changes either limit.
- A run in any unfinished state can be stopped.
- `problem-reported` pauses a run from `AGENT_WORKING`, and `design-wrong` from
  `WAITING_FOR_APPROVAL`.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A per step | Simple; one flaky step cannot use up another's attempts | A run that moves between agent and factory has no overall bound | PRD-003 FR-005, NFR-002 |
| Q2 A operator only | No new API, permission or audit event | A project cannot tighten its own limits | PRD-003 NFR-002 |
| Q3 A any unfinished state | A person can always end a run | Stopping races with running work, which must be tested | PRD-003 FR-006, AC-005 |
| Q4 A declare now | One state machine for the later milestones | Two transitions stay unused until PRD-004 and PRD-011 | PRD-004 FR-006, PRD-011 FR-003 |

## Anti-patterns

- Changing a run's state outside the declared transitions to stop or pause it.
- Letting a queued job of a stopped run start.
- Adding a per-project limit setting without a new decision.

## Verification

PRD-003 records the choices in its state machine, FR-006, NFR-002 and AC-005. Its implementation
tests that a step pauses the run after 3 failed attempts, that a sixth active run is refused, that
each unfinished state can be stopped and a finished one cannot, and that only the declared
transitions are accepted.
