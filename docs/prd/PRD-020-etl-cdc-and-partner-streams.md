---
id: PRD-020
title: Database changes and partner streams
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.6.0"
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-010
  - DEC-013
  - DEC-032
  - DEC-031
tags:
  - ingestion
---

# PRD-020: Database changes and partner streams

## Overview

Adds Kafka Connect source connectors: Debezium for PostgreSQL and MySQL changes, MirrorMaker 2 for partner Kafka and a Kinesis source. Demonstrable outcome: an insert, an update and a delete in a source database each reach the clean topic.

Depends on: PRD-019.

## Problem Statement

Polling a database misses deletes and loads the source. Change capture sees everything, including columns that nobody meant to share, and a stopped connector can fill the disk of the source database.

## Goals

- Capture every committed change, including deletes.
- Protect the source databases.
- Bring partner streams into the same topics and rules.

## Non-Goals

- Writing to source databases.
- Building connectors: only existing, licensed ones are used.

## Functional Requirements

- **FR-001**: The connectors MUST capture inserts, updates and deletes from registered PostgreSQL and MySQL tables, starting with a snapshot, and write them to raw topics.
- **FR-002**: A delete MUST reach the clean topic as a delete event with the key of the row.
- **FR-003**: A restarted connector MUST continue from its stored position.
- **FR-004**: A connector MUST capture only listed tables and columns, and columns classified as restricted MUST be excluded or masked before they reach Kafka.
- **FR-005**: A connector MUST use a database user that can only replicate and read the listed tables.
- **FR-006**: The service MUST mirror only listed topics from a partner Kafka cluster or Kinesis stream, and apply the validation of PRD-019 to them.
- **FR-007**: Connector configurations MUST be reviewed files in the repository, with plugins pinned by version and checksum and allowed by the license gate.

## Non-Functional Requirements

- **NFR-001**: A committed change MUST reach its raw topic within 10 seconds at p95.
- **NFR-002**: The service MUST raise an alarm when a PostgreSQL replication slot retains more than 5 GB.
- **NFR-003**: Restarting a connector MUST lose 0 changes.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002, NFR-001): An insert, an update and a delete appear in the clean topic in that order, within 10 seconds each.
- **AC-002** (Refs: FR-003, NFR-003): 1,000 changes made while the connector is stopped all arrive after its restart.
- **AC-003** (Refs: FR-004, FR-005): A restricted column is absent from Kafka, and the connector user cannot read an unlisted table.
- **AC-004** (Refs: FR-003, NFR-002): A stopped connector raises the alarm once its slot retains 5 GB.
- **AC-005** (Refs: FR-006): A listed partner topic is mirrored, and an unlisted one is not.
- **AC-006** (Refs: FR-007): A plugin with a changed checksum or a forbidden license fails CI.

## Rollout and Metrics

Ship behind the `etl.features.change-capture` feature flag, default off. Roll back by turning the flag off; the operator then removes the replication slot of each stopped PostgreSQL connector, as the runbook describes. Track `kbi.etl.cdc.changes` and `kbi.etl.cdc.lag`.

## Open Questions

None. DEC-032 resolved that this milestone is built and verified against synthetic databases and partner streams. A real one waits until the owner names it and who grants its replication rights. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
