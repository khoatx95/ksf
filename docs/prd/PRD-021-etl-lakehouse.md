---
id: PRD-021
title: Lakehouse archive and transforms
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.7.0"
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-013
  - DEC-017
  - DEC-032
  - DEC-030
  - DEC-031
tags:
  - lakehouse
---

# PRD-021: Lakehouse archive and transforms

## Overview

Adds the lake sink, the `transform-worker` module and the Spark jobs that turn raw files into bronze, silver and gold Delta tables. Demonstrable outcome: batch and streamed records of one dataset meet in one gold table, and running the job again changes nothing.

Depends on: PRD-016, PRD-017 and PRD-019.

## Problem Statement

Raw files are complete but unusable: they hold duplicates, nested JSON and half-finished runs. Kafka forgets events after 3 days, so without an archive nothing can be rebuilt.

## Goals

- Keep every raw event and record in the lake.
- Produce typed, deduplicated tables.
- Make each transform safe to repeat.

## Non-Goals

- Warehouse marts (PRD-022).
- Quality rules per dataset (PRD-023).

## Functional Requirements

- **FR-001**: The sink MUST write every raw topic to the lake as Parquet, partitioned by source and date.
- **FR-002**: The transforms MUST load only batch runs that have a manifest whose checksums match, and load each file once.
- **FR-003**: Silver tables MUST hold typed records with one row per business key, the latest version of each, and deletes applied.
- **FR-004**: Gold tables MUST be defined in reviewed files in the repository, each with an owner and a description.
- **FR-005**: Running a transform again on the same input MUST leave the tables unchanged.
- **FR-006**: Each dataset MUST be assigned in configuration to the `transform-worker` or to a Spark job, and the orchestrator MUST start both the same way.
- **FR-007**: An added column MUST flow through; a removed or retyped column MUST stop only its dataset and keep the last good version readable.
- **FR-008**: An operator MUST be able to restore a table to an earlier version.

## Non-Functional Requirements

- **NFR-001**: A completed batch run MUST be in its silver table within 30 minutes at p95.
- **NFR-002**: A raw event MUST be in the lake within 10 minutes at p95.
- **NFR-003**: A silver table MUST contain 0 duplicate business keys, and table versions MUST be restorable for 7 days.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-002): Every event of a test topic is in the lake within 10 minutes, under its source and date.
- **AC-002** (Refs: FR-002): A run without a manifest and a part with a wrong checksum are not loaded, and the second one is reported.
- **AC-003** (Refs: FR-003, FR-005, NFR-003): A dataset with duplicates, updates and a delete gives the expected silver rows, also after the job runs twice.
- **AC-004** (Refs: FR-004, FR-006, NFR-001): The same dataset gives the same gold table through the `transform-worker` and through Spark.
- **AC-005** (Refs: FR-007): A retyped column stops its dataset with an alert while the other datasets continue.
- **AC-006** (Refs: FR-008, NFR-003): A table is restored to its version of the previous day.

## Rollout and Metrics

Ship behind the `etl.features.lakehouse` feature flag, default off. Roll back by turning the flag off; raw files stay for 30 days, so tables can be rebuilt from that period only. Track `kbi.etl.lakehouse.rows-merged` and `kbi.etl.lakehouse.runs-failed`.

## Open Questions

None. DEC-032 resolved the engine (open-source Spark and Delta Lake), and DEC-030 the retention (bronze 30 days, silver and gold until their dataset is retired). DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
