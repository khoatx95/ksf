---
id: PRD-023
title: Data quality, alerts, retention and erasure
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.9.0"
security_impact: true
data_classification: restricted
capabilities:
  - audit-logging
audit:
  storage: database-and-ecs
  retention_days: 365
  store_rate_limited: false
related_decisions:
  - DEC-013
  - DEC-032
  - DEC-030
  - DEC-031
tags:
  - observability
---

# PRD-023: Data quality, alerts, retention and erasure

## Overview

Adds quality rules per dataset, alerts to the people who own the data, and the deletion of expired or erased data in every store. Demonstrable outcome: a stale source alerts its owner, and the data of one person is erased from the lake and the warehouse.

Depends on: PRD-020, PRD-021 and PRD-022.

## Problem Statement

A pipeline that runs without errors can still deliver late, incomplete or wrong data. Copies of personal data in Kafka, the lake and the warehouse also have to be found and deleted, which the architecture diagram does not cover.

## Goals

- Detect bad data before its consumers do.
- Send each alert to someone who can act on it.
- Delete data on time, in every copy.

## Non-Goals

- On-call schedules.
- Deciding which legal obligations apply: the owner states them in DEC-030.

## Functional Requirements

- **FR-001**: Each dataset MUST declare rules for freshness, row count, uniqueness and required values in the repository, and the service MUST check them after each load.
- **FR-002**: A failed blocking rule MUST stop the dataset from being published to gold tables and marts; a failed warning rule MUST only alert.
- **FR-003**: The service MUST alert on consumer lag, failed connectors, dead-letter volume, missing manifests, failed loads, jobs and dbt tests, and stale sources.
- **FR-004**: An alert MUST name the dataset, its owner and the runbook section, go to email or Slack, group repeats, and send a notice when it is resolved.
- **FR-005**: The service MUST show, for each table version, the runs and source versions it was built from.
- **FR-006**: The service MUST delete data older than the retention of its dataset from every store that holds it.
- **FR-007**: On an erasure request for a person, the service MUST delete that person's data from every store, including older table versions, and record the completion without the person's identifier.
- **FR-008**: Later milestones that add a store MUST add it to the retention and erasure jobs.

## Non-Functional Requirements

- **NFR-001**: An alert MUST be sent within 5 minutes after its condition starts.
- **NFR-002**: An erasure request MUST be complete within 14 days (DEC-030 Q6).
- **NFR-003**: Erasure and audit records MUST be kept for 365 days.
- **NFR-004**: The `raw` schema of the warehouse MUST keep rows for 30 days (DEC-031 Q3).

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A load with a duplicate key is not published, and the previous gold table stays readable.
- **AC-002** (Refs: FR-003, FR-004, NFR-001): Each listed condition, caused on purpose, sends one alert within 5 minutes and one notice when resolved.
- **AC-003** (Refs: FR-005): A gold table names the extraction run and source version behind it.
- **AC-004** (Refs: FR-006, NFR-004): With a fixed clock, expired partitions are gone from the lake and the warehouse, and the `raw` schema holds no row older than 30 days.
- **AC-005** (Refs: FR-007, NFR-002, NFR-003): After an erasure, no store or restorable table version contains the test person, and the record holds no identifier.
- **AC-006** (Refs: FR-008): CI fails when a declared store has no retention and erasure job.

## Rollout and Metrics

Ship behind the `etl.features.data-quality` feature flag, default off. Roll back by turning the flag off; quality rules then only report. Deleted data cannot be restored, so retention and erasure run in report-only mode for one week before they delete. Track `kbi.etl.quality.rules-failed` and `kbi.etl.quality.erasures-completed`.

## Open Questions

None. DEC-030 resolved the retention and erasure periods, and that this milestone is built with synthetic and masked public data. Real customer data stays blocked until the owner supplies the contract terms and a legal adviser confirms the 14 days for erasure. DEC-031 resolved the retention of the warehouse `raw` schema. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
