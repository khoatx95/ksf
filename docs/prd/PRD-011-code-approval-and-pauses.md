---
id: PRD-011
title: Code approval, pauses and reminders
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.11.0"
security_impact: true
data_classification: confidential
external_side_effects:
  - name: reminder-email
    protocol: smtp
    on_failure: transactional-outbox
related_decisions:
  - DEC-013
  - DEC-024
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
- **FR-005**: A member with the approver role MUST be able to clear a false alarm with a reason, which the
  audit trail and later approval pages show. The same person MAY then approve the code.
- **FR-006**: The service MUST remind the responsible people, in the console and by email, about runs
  waiting for approval or paused.
- **FR-007**: A failed email MUST be retried from a transactional outbox and MUST NOT change run state.

## Non-Functional Requirements

- **NFR-001**: A first reminder MUST appear within 24 hours of a run waiting, and repeat every 24 hours.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A code version changed after review cannot be approved.
- **AC-002** (Refs: FR-003, FR-004): A "design is wrong" verdict pauses the run, and redoing the design returns it to step 1.
- **AC-003** (Refs: FR-005): A cleared alarm is listed with the person and reason on the approval page.
- **AC-004** (Refs: FR-006, NFR-001): A run waiting for 24 hours produces a reminder in the console and an email.
- **AC-005** (Refs: FR-007): With the mail server down, the run is unchanged and the email is sent after
  the server returns.

## Rollout and Metrics

Ship behind the `factory.features.code-approval` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.runs.paused` and `kbi.factory.alarms.cleared`.

## Open Questions

None. DEC-024 resolved who clears a false alarm (an approver, who may also approve) and where reminders appear (console and email).
