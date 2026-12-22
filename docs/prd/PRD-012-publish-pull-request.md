---
id: PRD-012
title: Publish a pull request
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.12.0"
security_impact: true
data_classification: confidential
external_side_effects:
  - name: git-host-publish
    protocol: http
    on_failure: transactional-outbox
related_decisions:
  - DEC-013
  - DEC-024
tags:
  - publish
---

# PRD-012: Publish a pull request

## Overview

Adds pipeline step 7: the approved code and spec become one pull request. Demonstrable outcome: the first complete greenfield run, from input to a pull request that a person merges.

Depends on: PRD-011.

## Problem Statement

The approved content has to reach the repository unchanged, without overwriting work done by people.

## Goals

- Publish exactly what was approved.
- Never rewrite history.
- Stop when a person has edited the branch.

## Non-Goals

- Reacting to merge and CI results (PRD-013).
- Merging pull requests.

## Functional Requirements

- **FR-001**: Publishing MUST create or update one GitHub pull request per run that contains the approved
  code and the spec, through the GitHub REST API.
- **FR-002**: Publishing MUST check the latest `main` for conflicts, including migration order, and return a conflicting run to step 3.
- **FR-003**: A republish MUST add commits and MUST NOT force-push.
- **FR-004**: A branch edited by hand MUST pause the run without overwriting the edit.
- **FR-005**: A publish step that is rerun after a crash MUST NOT create a second pull request.
- **FR-006**: The factory's Git credential MUST be a GitHub App installation token limited to the project's
  repository.

## Non-Functional Requirements

- **NFR-001**: Publishing MUST complete within 2 minutes at p95 while the Git host is available.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001): The pull request diff equals the approved digest content.
- **AC-002** (Refs: FR-002): Two migrations with the same version number send the run back to step 3.
- **AC-003** (Refs: FR-003, FR-004): A manual commit on the run branch pauses the run and stays in the branch.
- **AC-004** (Refs: FR-005): Killing the worker after the pull request is created still yields one pull request.
- **AC-005** (Refs: FR-006): The credential is refused by another repository.

## Rollout and Metrics

Ship behind the `factory.features.publish` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.publishes.completed` and `kbi.factory.publishes.conflicted`.

## Open Questions

None. DEC-024 resolved the first Git host (GitHub) and the client (the GitHub REST API, with no new dependency).
