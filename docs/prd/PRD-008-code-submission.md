---
id: PRD-008
title: Code submission
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.8.0"
security_impact: true
data_classification: confidential
capabilities:
  - idempotency
related_decisions:
  - DEC-013
  - DEC-018
  - DEC-022
tags:
  - pipeline
---

# PRD-008: Code submission

## Overview

Adds pipeline step 4: the agent writes code and tests and submits them with `submit_code`. Demonstrable outcome: an agent's changes are stored as an exact, reviewable code version, and unsafe submissions are refused.

Depends on: PRD-007.

## Problem Statement

Code arrives from an untrusted client over an unreliable connection, sometimes late. The factory needs one exact version to build, review and approve.

## Goals

- Accept changes and deletions against a known base.
- Refuse edits to locked files.
- Survive retries, large changes and late work.

## Non-Goals

- Compiling or testing the code (PRD-009).

## Functional Requirements

- **FR-001**: `submit_code` MUST accept changed files, deleted files, wanted libraries, a base version and a request ID.
- **FR-002**: A submission that touches a locked file or a path outside the project MUST be refused as a whole.
- **FR-003**: A large change MUST be accepted in parts, and MUST take effect only when all parts are present and their digest matches.
- **FR-004**: A repeated request ID MUST return the first result.
- **FR-005**: Late work, sent after the claim expired, MUST be accepted only if the base version is unchanged and no other agent holds the claim.
- **FR-006**: The task MUST require each test to name the numbered rule it covers with a JUnit `@Tag`,
  for example `@Tag("BR-001")`.

## Non-Functional Requirements

- **NFR-001**: One part MUST be at most 1 MiB and one submission at most 32 MiB.
- **NFR-002**: An incomplete multi-part submission MUST be discarded after 60 minutes.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-006): A valid submission creates a code version that records changes, deletions, libraries and rule names.
- **AC-002** (Refs: FR-002): A change to the CI file, or to a path containing `..`, stores nothing.
- **AC-003** (Refs: FR-003, NFR-001, NFR-002): A submission with a missing part has no effect and is removed after 60 minutes.
- **AC-004** (Refs: FR-004): Resending a part or a submission creates no second version.
- **AC-005** (Refs: FR-005): Late work against an unchanged base is accepted, and late work after another agent claimed the task is refused.

## Rollout and Metrics

Ship behind the `factory.features.code-submission` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.code.submissions` and `kbi.factory.code.refused`.

Submitted content is not scanned for malware under the exception of DEC-018. The exception ends when
an endpoint serves artifacts or a non-text upload is accepted: decide the scanning again before
turning on any such endpoint.

## Open Questions

None. DEC-022 resolved how a test names its rule (`@Tag`).
