---
id: PRD-015
title: ETL foundation and source registry
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.1.0"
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
  - DEC-016
  - DEC-032
  - DEC-031
tags:
  - foundation
---

# PRD-015: ETL foundation and source registry

## Overview

Creates the `etl` service and its `source-registry` module: the list of every source, with its connection, target dataset, schedule, owner and data classification. Demonstrable outcome: an administrator registers a source, a reader sees it without its secret, and the change appears in the audit trail.

Depends on: no earlier ETL milestone; it uses the Keycloak of PRD-001.

## Problem Statement

Every later module needs to know which sources exist, who owns them and how to reach them. Without one registry, each module keeps its own list, and credentials spread through configuration files.

## Goals

- Hold the definition of every source in one place.
- Keep credentials in Vault and nowhere else.
- Give later modules one authentication, role and audit foundation.

## Non-Goals

- Reading data from a source (PRD-017, PRD-018 and PRD-020).
- Running schedules (PRD-016).
- Separate tenants: the service serves one organization.

## Functional Requirements

- **FR-001**: The service MUST authenticate people and machine clients through Keycloak and reject other requests with HTTP 401.
- **FR-002**: The service MUST give each caller a role (administrator, operator or reader) and reject an operation outside that role with HTTP 403.
- **FR-003**: An administrator MUST be able to register, change and disable a source with its type, endpoint, target dataset, schedule, owner, ordering key and data classification.
- **FR-004**: The registry MUST accept a credential only as a reference to a Vault path, and MUST NOT store, return or log a secret value.
- **FR-005**: The registry MUST accept only endpoints that use TLS and whose host is on a list the operator maintains, and MUST refuse private and link-local addresses outside that list.
- **FR-006**: Each change to a source MUST create a new version, and a run or connector MUST record the version it used.
- **FR-007**: The service MUST write an audit event for every change, with actor, action, target, time and trace ID.

## Non-Functional Requirements

- **NFR-001**: At p95, registry reads and writes MUST complete within 500 ms, and 99.5% of requests over 30 days MUST finish without a server error (DEC-013 K38).
- **NFR-002**: Audit events MUST be kept for 365 days (DEC-013 K11 Q13f).
- **NFR-003**: A credential rotated in Vault MUST be in use within 5 minutes, without a restart.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A request without a token receives HTTP 401, and a reader who changes a source receives HTTP 403.
- **AC-002** (Refs: FR-003, FR-006, NFR-001): Changing the schedule of a source creates version 2, and version 1 stays readable.
- **AC-003** (Refs: FR-004, NFR-003): No API response, log line or database row contains the test secret, and a rotated secret is used within 5 minutes.
- **AC-004** (Refs: FR-005): An endpoint without TLS, a host outside the list and a link-local address are each refused.
- **AC-005** (Refs: FR-007, NFR-002): Disabling a source produces one audit event that the service's database role cannot update or delete.

## Rollout and Metrics

Ship behind the `etl.features.source-registry` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.etl.sources.registered` and `kbi.etl.sources.disabled`.

## Open Questions

None. DEC-032 resolved the service shape (one image, separate containers), the Java version (21), the environment (open-source tools on Docker Compose) and the first sources (synthetic samples of an API, an event sender and a database until the real ones are named). DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
