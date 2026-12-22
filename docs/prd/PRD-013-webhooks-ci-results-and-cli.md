---
id: PRD-013
title: Git webhooks, CI results and CLI
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.13.0"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
  - DEC-024
tags:
  - integration
---

# PRD-013: Git webhooks, CI results and CLI

## Overview

Closes the loop: merge and CI results return to the factory through signed webhooks or the CLI. Demonstrable outcome: a merged pull request completes its run, and a failed check reruns once and then returns the run to the agent.

Depends on: PRD-012.

## Problem Statement

Without feedback the factory cannot tell a merged run from an abandoned one, and lost or repeated events corrupt run state.

## Goals

- End runs when their pull request is merged or closed.
- Act on CI failures.
- Tolerate duplicate and missed events.

## Non-Goals

- Running the customer's CI or deployments.
- Approving through the CLI.

## Functional Requirements

- **FR-001**: The service MUST accept GitHub webhooks only with a valid signature.
- **FR-002**: A repeated event MUST have no further effect, and the service MUST look up results of events it missed.
- **FR-003**: A merged or closed pull request MUST end its run.
- **FR-004**: A failed CI check MUST be rerun once, and a second failure MUST return the run to step 3.
- **FR-005**: A commit added after approval MUST be reported as needing review by the team.
- **FR-006**: A Git event MUST NOT start a run. Only a person, an agent or the CLI starts one, so the
  factory's own changes never do.
- **FR-007**: A CLI, written in Java and released as a runnable jar, MUST be able to start a run and record merge and CI results with the same access checks as REST.

## Non-Functional Requirements

- **NFR-001**: A valid webhook MUST be acknowledged within 2 seconds at p95.
- **NFR-002**: A missed merge or CI result MUST be recovered within 15 minutes.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001): A forged signature is rejected and changes nothing.
- **AC-002** (Refs: FR-002, NFR-002): Delivering an event twice changes state once, and a dropped merge event is found within 15 minutes.
- **AC-003** (Refs: FR-003, FR-004): A merge completes the run, and two failed checks return it to step 3.
- **AC-004** (Refs: FR-005, FR-006): A manual commit is flagged, and no push, the factory's own included, starts a run.
- **AC-005** (Refs: FR-007): The CLI starts a run and is refused for another project.

## Rollout and Metrics

Ship behind the `factory.features.webhooks` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.webhooks.received` and `kbi.factory.webhooks.rejected`.

## Open Questions

None. DEC-024 resolved that no event starts a run and that the CLI is written in Java and released as a runnable jar.
