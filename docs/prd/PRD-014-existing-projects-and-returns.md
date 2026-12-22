---
id: PRD-014
title: Existing projects and returns to the latest main
service: control-plane
status: draft
owner: "@khoatx95"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
tags:
  - brownfield
---

# PRD-014: Existing projects and returns to the latest main

## Overview

Lets runs change an existing product and recover when `main` moves. Demonstrable outcome: a second feature is added to a published product, including a run whose `main` changed under it.

Depends on: PRD-013.

## Problem Statement

Most work after the first release changes existing code. Regenerating from a starter would lose it, and applying old changes blindly would break it.

## Goals

- Base a run on the latest `main`.
- Reapply work when `main` moves and make conflicts visible.
- Keep database changes additive.

## Non-Goals

- Removing old database columns, which stays a manual task.
- Importing repositories that the factory did not create.

## Functional Requirements

- **FR-001**: For an existing product, scaffolding MUST start from the latest `main`, and the current spec MUST be the one in `main`.
- **FR-002**: On a return to step 3 the factory MUST reapply the run's code onto the latest `main` and mark conflicts for the agent.
- **FR-003**: If `main` no longer fits the approved design, the run MUST pause.
- **FR-004**: New migrations MUST only add, and existing migrations MUST NOT change.
- **FR-005**: The design review MUST show breaking changes against the contract in `main`.

## Non-Functional Requirements

- **NFR-001**: Reapplying a run of up to 500 changed files MUST finish within 2 minutes.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-005): A second run shows as breaking a field removal against the contract in `main`.
- **AC-002** (Refs: FR-002, NFR-001): A conflicting change on `main` yields marked conflicts in the agent's files.
- **AC-003** (Refs: FR-003): Removing on `main` an entity that the design extends pauses the run.
- **AC-004** (Refs: FR-004): A submission that edits an existing migration is refused.

## Rollout and Metrics

Ship behind the `control-plane.features.brownfield` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.control-plane.returns.conflicted`.

## Open Questions

- How does the factory decide that `main` no longer fits the design?
- Will importing existing repositories be a later milestone?
