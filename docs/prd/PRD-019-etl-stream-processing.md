---
id: PRD-019
title: Stream processing and dead letters
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.5.0"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-010
  - DEC-011
  - DEC-013
  - DEC-032
  - DEC-030
  - DEC-031
tags:
  - streaming
---

# PRD-019: Stream processing and dead letters

## Overview

Adds the `stream-processor` module: it validates, deduplicates, enriches and normalizes raw events into clean topics, and isolates the ones it cannot process. Demonstrable outcome: duplicates appear once in the clean topic, and an invalid event can be fixed and replayed.

Depends on: PRD-018.

## Problem Statement

Raw events contain duplicates, old formats and errors. If each consumer cleans them, each gets different numbers; if one bad event stops the stream, all data stops.

## Goals

- Give all consumers one clean version of each event.
- Keep bad events out of the way, and recoverable.
- Preserve the order of events with the same key.

## Non-Goals

- Aggregates for reporting (PRD-021 and PRD-022).
- Streaming features (PRD-027).

## Functional Requirements

- **FR-001**: The processor MUST validate each raw event against its registered schema and write valid events to `etl.clean-<dataset>.v1`.
- **FR-002**: The processor MUST write an event it cannot process to `etl.raw-<dataset>.v1.dlt` with the error, source topic, partition, offset and schema version, and continue with the next event.
- **FR-003**: The processor MUST drop an event whose ID it has already processed for the same source within the deduplication window.
- **FR-004**: The processor MUST write clean events as CloudEvents with UTC timestamps, and enrich them from reference datasets held in Kafka.
- **FR-005**: The processor MUST keep the order of events that share a key.
- **FR-006**: A crash MUST NOT lead to a lost or repeated clean event for readers that read only committed events.
- **FR-007**: An operator MUST be able to replay selected dead letters after a fix, and each replay MUST be in the audit trail.

## Non-Functional Requirements

- **NFR-001**: At 1,000 events per second, an event MUST reach its clean topic within 5 seconds at p95.
- **NFR-002**: The deduplication window MUST be 24 hours, and dead letters MUST be kept for 7 days (DEC-030 Q6).
- **NFR-003**: Processing MUST resume within 2 minutes after an instance is lost.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-004, NFR-001): A valid event appears in the clean topic within 5 seconds as a CloudEvent with its enriched fields.
- **AC-002** (Refs: FR-002): One invalid event between two valid ones reaches the dead-letter topic with its error, and both valid ones reach the clean topic.
- **AC-003** (Refs: FR-003, NFR-002): The same event sent 3 times within 24 hours appears once.
- **AC-004** (Refs: FR-005, FR-006, NFR-003): Killing an instance under load leaves every committed clean event present once and in key order.
- **AC-005** (Refs: FR-007): A corrected dead letter is replayed once and the audit trail names who replayed it.

## Rollout and Metrics

Ship behind the `etl.features.stream-processing` feature flag, default off. Roll back by turning the flag off; raw events wait in Kafka for up to 3 days and are processed when the flag is on again. Track `kbi.etl.stream.processed` and `kbi.etl.stream.dead-lettered`.

## Open Questions

None. DEC-032 resolved the deduplication window (24 hours). DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
