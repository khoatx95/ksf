---
id: PRD-016
title: Batch orchestrator and state store
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.2.0"
security_impact: true
data_classification: confidential
state_machine:
  states:
    - name: QUEUED
      terminal: false
    - name: RUNNING
      terminal: false
    - name: COMPLETED
      terminal: true
    - name: FAILED
      terminal: false
    - name: STOPPED
      terminal: true
  transitions:
    - from: QUEUED
      event: start
      to: RUNNING
    - from: QUEUED
      event: stop
      to: STOPPED
    - from: RUNNING
      event: worker-lost
      to: QUEUED
    - from: RUNNING
      event: complete
      to: COMPLETED
    - from: RUNNING
      event: attempts-exhausted
      to: FAILED
    - from: RUNNING
      event: stop
      to: STOPPED
    - from: FAILED
      event: restart
      to: QUEUED
      recovery: true
    - from: FAILED
      event: abandon
      to: STOPPED
related_decisions:
  - DEC-013
  - DEC-032
  - DEC-031
tags:
  - orchestrator
---

# PRD-016: Batch orchestrator and state store

## Overview

Adds the `orchestrator` module: it starts batch jobs on their schedule, holds run state and stores the cursor of each source. Demonstrable outcome: a stub job runs on schedule, survives a killed worker and continues from its last cursor.

Depends on: PRD-015.

## Problem Statement

Extraction, transforms, dbt and embedding runs each need schedules, retries and a record of how far they got. A cursor that moves before its data is safe loses records without any error.

## Goals

- Run every batch job from one place.
- Make a restarted job continue instead of starting over.
- Move a cursor only after its data is durable.

## Non-Goals

- The work inside a job (PRD-017, PRD-021, PRD-022 and PRD-029).
- A visual workflow editor.
- Stream processing, which runs continuously (PRD-019).

## Functional Requirements

- **FR-001**: The orchestrator MUST start the job of each enabled source on its registered schedule, and an operator MUST be able to start one on request.
- **FR-002**: The orchestrator MUST run at most one live run per source, and MUST replace all missed schedules of a source with one catch-up run.
- **FR-003**: A run MUST follow only the declared state machine; any other transition is refused with HTTP 409.
- **FR-004**: A run whose worker stops responding MUST continue from its last committed step on another worker, without repeating a committed step.
- **FR-005**: The state store MUST advance a cursor only when the job reports that its output is durable.
- **FR-006**: An operator MUST be able to stop a run, reset a cursor and start a backfill for a date range; a backfill MUST NOT move the live cursor.
- **FR-007**: The orchestrator MUST support dependencies between jobs, so that a transform starts only after the runs it reads have completed.

## Non-Functional Requirements

- **NFR-001**: A scheduled run MUST start within 60 seconds of its time in 99% of cases.
- **NFR-002**: A run held by a dead worker MUST continue within 2 minutes.
- **NFR-003**: A failing step MUST be tried at most 3 times before the run fails.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001): A job scheduled each minute starts within 60 seconds of its time.
- **AC-002** (Refs: FR-002): After a 3-hour outage, an hourly source gets one catch-up run, and a second concurrent run is refused.
- **AC-003** (Refs: FR-003, FR-004, NFR-002): Killing the worker during step 2 completes the run with steps 1 and 2 each applied once.
- **AC-004** (Refs: FR-005, NFR-003): A job that fails 3 times leaves the cursor where it was.
- **AC-005** (Refs: FR-006): A backfill of last month completes and the live cursor is unchanged; the reset of a cursor is in the audit trail.
- **AC-006** (Refs: FR-007): A transform waits for both runs it reads, and does not start when one fails.

## Rollout and Metrics

Ship behind the `etl.features.orchestrator` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Schedules do not run while the flag is off. Track `kbi.etl.runs.started` and `kbi.etl.runs.failed`.

## Open Questions

None. DEC-032 resolved that the tables of Quartz and Spring Batch keep their own names and columns, in their own database schema. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
