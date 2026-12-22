---
id: PRD-011
title: Code approval, pauses and reminders
service: control-plane
status: draft
owner: "@khoatx95"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
tags:
  - approval
---

# PRD-011: Code approval, pauses and reminders

## Overview

Adds the second human gate and the console actions for paused runs. Demonstrable outcome: a person approves an exact code version, or resolves a paused run by resuming, stopping or returning to design.

Depends on: PRD-010.

## Problem Statement

Automated checks cannot accept risk. Paused and waiting runs stall silently unless a person is told and has clear actions.

## Goals

- Approve exactly the reviewed code.
- Give every paused run a way forward.
- Remind people about waiting work.

## Non-Goals

- Publishing the approved code (PRD-012).

## Functional Requirements

- **FR-001**: The code review page MUST show risks, cleared alarms, added libraries, test gaps and deleted tests.
- **FR-002**: Code approval MUST use the passkey, digest and second-approver rules of PRD-006.
- **FR-003**: A rejection MUST return the run to the agent to fix the code, and a "design is wrong" verdict MUST pause the run.
- **FR-004**: For a paused run a person with permission MUST be able to resume with new retries, stop, or redo the design from step 1.
- **FR-005**: A person with permission MUST be able to clear a false alarm with a reason, which the audit trail and later approval pages show.
- **FR-006**: The console MUST remind the responsible people about runs waiting for approval or paused.

## Non-Functional Requirements

- **NFR-001**: A first reminder MUST appear within 24 hours of a run waiting, and repeat every 24 hours.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A code version changed after review cannot be approved.
- **AC-002** (Refs: FR-003, FR-004): A "design is wrong" verdict pauses the run, and redoing the design returns it to step 1.
- **AC-003** (Refs: FR-005): A cleared alarm is listed with the person and reason on the approval page.
- **AC-004** (Refs: FR-006, NFR-001): A run waiting for 24 hours produces a reminder.

## Rollout and Metrics

Ship behind the `control-plane.features.code-approval` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.control-plane.runs.paused` and `kbi.control-plane.alarms.cleared`.

## Open Questions

- Which role may clear a false alarm, and can the same person then approve the code?
- Are reminders shown only in the console, or also sent by email or chat?
