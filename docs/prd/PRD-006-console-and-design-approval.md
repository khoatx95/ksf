---
id: PRD-006
title: Web console and design approval
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.6.0"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
  - DEC-021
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

- **FR-001**: The console, a React and TypeScript single-page application that authenticates at Keycloak
  with PKCE and calls the REST API with bearer tokens, MUST let a member submit an input, view runs and their history, stop a run and release a stuck claim.
- **FR-002**: The design review MUST show the spec, assumptions, open questions, the API contract, the schema and breaking changes against the previously approved design.
- **FR-003**: The console MUST show what changed since the reviewer's last review.
- **FR-004**: Approval and rejection MUST be possible only in the console, each confirmed by a fresh passkey assertion that the factory verifies, with its challenge bound to
  the digest being decided, and an agent token MUST never approve.
- **FR-005**: An approval MUST record the digest of the approved version, and a later change MUST need a new approval.
- **FR-006**: A project that requires a second approver MUST NOT proceed until two different approvers approve the same digest.
- **FR-007**: A rejection MUST carry a reason and return the run to the agent to redo the spec or the design.
- **FR-008**: Approval MUST be refused while the spec has an unanswered open question. A person answers
  in the rejection reason, and the agent submits a new spec version with the answers.
- **FR-009**: A member MUST be able to register and remove a passkey, only after an authentication at
  most 5 minutes old and never with an agent token. The factory MUST store only public credential data
  and single-use challenges, and MUST keep no HTTP session.
- **FR-010**: The person who started a run MUST be able to approve it if they hold the approver role.

## Non-Functional Requirements

- **NFR-001**: A passkey assertion used for approval MUST be at most 5 minutes old.
- **NFR-002**: Review pages MUST render within 2 seconds at p95.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-002): A developer submits an input, sees the run and stops it.
- **AC-002** (Refs: FR-002, FR-003): After a rejected design is resubmitted, the review marks the removed endpoint as breaking and shows the difference.
- **AC-003** (Refs: FR-004, NFR-001): An approval with a 6-minute-old assertion, a replayed one, one for
  another digest or with an agent token is refused.
- **AC-004** (Refs: FR-005): Approving version 2 after version 3 arrives is refused.
- **AC-005** (Refs: FR-006): One approver cannot satisfy both approvals.
- **AC-006** (Refs: FR-007): A rejection with a reason appears in the agent's next `get_task`.
- **AC-007** (Refs: FR-008): A design whose spec has an unanswered question cannot be approved.
- **AC-008** (Refs: FR-009): An agent token and a 6-minute-old authentication cannot register a passkey.
- **AC-009** (Refs: FR-010): An approver approves a run that they started.

## Rollout and Metrics

Ship behind the `factory.features.console` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.approvals.granted` and `kbi.factory.approvals.rejected`.

## Open Questions

None. DEC-021 resolved the console technology (React and TypeScript), who verifies the passkey (the factory) and that the person who started a run may approve it.
