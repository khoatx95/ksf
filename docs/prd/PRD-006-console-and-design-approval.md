---
id: PRD-006
title: Web console and design approval
service: control-plane
status: draft
owner: "@khoatx95"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
tags:
  - console
  - approval
---

# PRD-006: Web console and design approval

## Overview

Adds the web console and the first human gate. A person reviews the spec and design, then approves or rejects with a fresh passkey confirmation. Demonstrable outcome: the full agent-to-approved-design loop, which is useful on its own.

Depends on: PRD-005.

## Problem Statement

An agent's design cannot be allowed to reach code generation without an accountable person approving exactly what they read.

## Goals

- Submit, approve, reject and stop runs from a browser.
- Bind each approval to one exact version and one person.
- Show what changed since the reviewer last looked.

## Non-Goals

- Code approval (PRD-011).
- Reminders (PRD-011).

## Functional Requirements

- **FR-001**: The console MUST let a member submit an input, view runs and their history, stop a run and release a stuck claim.
- **FR-002**: The design review MUST show the spec, assumptions, open questions, the API contract, the schema and breaking changes against the previously approved design.
- **FR-003**: The console MUST show what changed since the reviewer's last review.
- **FR-004**: Approval and rejection MUST be possible only in the console, each confirmed by a fresh passkey assertion, and an agent token MUST never approve.
- **FR-005**: An approval MUST record the digest of the approved version, and a later change MUST need a new approval.
- **FR-006**: A project that requires a second approver MUST NOT proceed until two different approvers approve the same digest.
- **FR-007**: A rejection MUST carry a reason and return the run to the agent to redo the spec or the design.

## Non-Functional Requirements

- **NFR-001**: A passkey assertion used for approval MUST be at most 5 minutes old.
- **NFR-002**: Review pages MUST render within 2 seconds at p95.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-002): A developer submits an input, sees the run and stops it.
- **AC-002** (Refs: FR-002, FR-003): After a rejected design is resubmitted, the review marks the removed endpoint as breaking and shows the difference.
- **AC-003** (Refs: FR-004, NFR-001): An approval with a 6-minute-old assertion or with an agent token is refused.
- **AC-004** (Refs: FR-005): Approving version 2 after version 3 arrives is refused.
- **AC-005** (Refs: FR-006): One approver cannot satisfy both approvals.
- **AC-006** (Refs: FR-007): A rejection with a reason appears in the agent's next `get_task`.

## Rollout and Metrics

Ship behind the `control-plane.features.console` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.control-plane.approvals.granted` and `kbi.control-plane.approvals.rejected`.

## Open Questions

- Which console technology is used? Production code keeps no HTTP session (DEC-013 K30 Q2), which constrains how browser authentication works.
- Is the passkey registered with the identity provider or with the factory?
- May the person who started a run also approve it?
