---
id: PRD-002
title: Versioned specs and artifact storage
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.2.0"
security_impact: true
data_classification: confidential
capabilities:
  - audit-logging
audit:
  storage: database-and-ecs
  retention_days: 365
  store_rate_limited: false
related_decisions:
  - DEC-013
  - DEC-017
---

# PRD-002: Versioned specs and artifact storage

## Overview

Stores project inputs as immutable versions, and large artifacts (code, build logs) in object storage. Demonstrable outcome: a developer submits an input through REST, submits a change, and reads both versions.

Depends on: PRD-001.

## Problem Statement

Runs, approvals and builds need an exact input. A mutable document makes it impossible to know what a person approved.

## Goals

- Make every input and artifact immutable and addressable.
- Keep metadata in PostgreSQL and large content in object storage.
- Back up both so a loss is recoverable.

## Non-Goals

- Interpreting requirements (PRD-005).
- Treating the spec merged into `main` as current (PRD-014).

## Functional Requirements

- **FR-001**: A developer MUST be able to submit a project input, which the service stores as a new version with author, time and SHA-256 digest.
- **FR-002**: The service MUST never change a stored version, and MUST let a member list and read earlier versions of their project.
- **FR-003**: The service MUST store artifacts in object storage under a project-scoped key, and verify the digest on each read.
- **FR-004**: The service MUST reject an input or artifact above the configured size limit with HTTP 413.
- **FR-005**: An operator MUST be able to back up and restore PostgreSQL and object storage with a documented procedure.
- **FR-006**: The service MUST delete the content of an expired build log or superseded code artifact, keep its metadata and digest, write an audit event, and report a later read as expired.

## Non-Functional Requirements

- **NFR-001**: One input version MUST be accepted up to 1 MiB and one artifact up to 64 MiB.
- **NFR-002**: Backups MUST run at least every 24 hours, and a restore drill MUST pass on each change to the backup procedure.
- **NFR-003**: A build log MUST expire 90 days after it is stored, and a superseded code artifact 90 days after it is superseded, or 365 days when an approval names it (DEC-017). Expired content MUST be deleted within 24 hours. Input versions and current artifacts MUST NOT expire.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): Two submissions produce versions 1 and 2, and version 1 reads back byte for byte.
- **AC-002** (Refs: FR-003): An artifact altered in storage fails the digest check and is not returned.
- **AC-003** (Refs: FR-004, NFR-001): A 2 MiB input receives HTTP 413 and no version is created.
- **AC-004** (Refs: FR-005, NFR-002): A restore into an empty environment returns the same versions and digests.
- **AC-005** (Refs: FR-006, NFR-003): With the clock 92 days ahead, an expired build log keeps its metadata and digest, its content is gone and one audit event records the deletion, while a superseded artifact named by an approval and an input version still read back.

## Rollout and Metrics

Ship behind the `factory.features.specs` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.specs.versions` and `kbi.factory.artifacts.bytes`.

## Open Questions

None. DEC-017 resolved the object storage (SeaweedFS locally, any S3-compatible service when hosted, through the AWS SDK for Java) and the retention of build logs and superseded code artifacts.
