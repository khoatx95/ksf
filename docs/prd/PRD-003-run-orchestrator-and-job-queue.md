---
id: PRD-003
title: Run orchestrator and job queue
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.3.0"
security_impact: true
data_classification: confidential
state_machine:
  states:
    - name: CREATED
      terminal: false
    - name: WAITING_FOR_AGENT
      terminal: false
    - name: AGENT_WORKING
      terminal: false
    - name: FACTORY_RUNNING
      terminal: false
    - name: WAITING_FOR_APPROVAL
      terminal: false
    - name: PAUSED
      terminal: false
    - name: COMPLETED
      terminal: true
    - name: STOPPED
      terminal: true
  transitions:
    - from: CREATED
      event: start
      to: WAITING_FOR_AGENT
    - from: WAITING_FOR_AGENT
      event: claim
      to: AGENT_WORKING
    - from: AGENT_WORKING
      event: claim-expired
      to: WAITING_FOR_AGENT
    - from: AGENT_WORKING
      event: submit
      to: FACTORY_RUNNING
    - from: FACTORY_RUNNING
      event: needs-agent
      to: WAITING_FOR_AGENT
    - from: FACTORY_RUNNING
      event: needs-approval
      to: WAITING_FOR_APPROVAL
    - from: FACTORY_RUNNING
      event: limit-reached
      to: PAUSED
    - from: WAITING_FOR_APPROVAL
      event: approve
      to: FACTORY_RUNNING
    - from: WAITING_FOR_APPROVAL
      event: reject
      to: WAITING_FOR_AGENT
    - from: PAUSED
      event: resume
      to: WAITING_FOR_AGENT
    - from: AGENT_WORKING
      event: problem-reported
      to: PAUSED
    - from: WAITING_FOR_APPROVAL
      event: design-wrong
      to: PAUSED
    - from: CREATED
      event: stop
      to: STOPPED
    - from: WAITING_FOR_AGENT
      event: stop
      to: STOPPED
    - from: AGENT_WORKING
      event: stop
      to: STOPPED
    - from: FACTORY_RUNNING
      event: stop
      to: STOPPED
    - from: WAITING_FOR_APPROVAL
      event: stop
      to: STOPPED
    - from: PAUSED
      event: stop
      to: STOPPED
    - from: FACTORY_RUNNING
      event: complete
      to: COMPLETED
related_decisions:
  - DEC-013
  - DEC-019
tags:
  - orchestrator
---

# PRD-003: Run orchestrator and job queue

## Overview

Adds the pipeline run, its state machine and a PostgreSQL job queue for factory-run steps. Demonstrable outcome: a run with stub steps moves through its states, survives a process kill in the middle of a step, and can be stopped.

Depends on: PRD-001, PRD-002.

## Problem Statement

A run spans hours and involves an agent, the factory and people. Without durable state and safe reruns, a restart loses work or repeats a side effect.

## Goals

- Hold run state in one place.
- Execute factory steps at least once with an effect applied once.
- Bound retries and concurrent runs.

## Non-Goals

- Any real pipeline step (PRD-005 onward).
- Agent claims over MCP (PRD-004).
- A message broker: the queue lives in PostgreSQL.

## Functional Requirements

- **FR-001**: A developer MUST be able to start a run from a stored input version and read its state and history.
- **FR-002**: The service MUST allow only the transitions of the declared state machine and reject any other with HTTP 409.
- **FR-003**: The service MUST persist each factory step as a job in PostgreSQL in the same transaction as the state change that requires it.
- **FR-004**: A job whose worker stops responding MUST become available again, and rerunning it MUST NOT apply its effect twice.
- **FR-005**: The service MUST pause a run that reaches its retry limit, and MUST reject a new run that exceeds the project's limit of active runs.
- **FR-006**: A member with permission MUST be able to stop a run in any unfinished state, after which no further job of that run starts.

## Non-Functional Requirements

- **NFR-001**: A job held by a dead worker MUST become available again within 2 minutes.
- **NFR-002**: Each step of a run MUST be limited to 3 attempts, and each project to 5 active runs. These are defaults that only an operator can change, in the service configuration (DEC-019).
- **NFR-003**: A queued job MUST start within 5 seconds at p95 while a worker is idle.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A started run is visible with its history, and approving a run that is not waiting for approval receives HTTP 409.
- **AC-002** (Refs: FR-003, FR-004, NFR-001): Killing the worker during a step leads to one completed effect after the job is taken again.
- **AC-003** (Refs: FR-005, NFR-002): A step that fails 3 times leaves the run `PAUSED`, and a sixth active run is refused.
- **AC-004** (Refs: FR-006, NFR-003): Stopping a run with a queued job leaves the job unexecuted.
- **AC-005** (Refs: FR-006): A run in each unfinished state can be stopped, and stopping a completed or stopped run receives HTTP 409.

## Rollout and Metrics

Ship behind the `factory.features.runs` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.runs.started` and `kbi.factory.jobs.retried`.

## Open Questions

None. DEC-019 resolved how retries are counted and who may change the limits.
