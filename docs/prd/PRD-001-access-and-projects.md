---
id: PRD-001
title: Identity, projects and audit foundation
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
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
tags:
  - foundation
---

# PRD-001: Identity, projects and audit foundation

## Overview

Creates the `factory` Spring Boot service with authentication, roles, isolated projects and an append-only audit trail. Demonstrable outcome: two users in different projects see only their own project, and every change appears in the audit trail.

Depends on: no earlier milestone.

## Problem Statement

Every later capability acts on behalf of a person or an agent inside one project. Without identity, isolation and audit in place first, each later milestone would add its own access checks and leave gaps.

## Goals

- Run one service that later milestones extend.
- Enforce roles and project isolation in one place for every entry point.
- Record who changed what, permanently.

## Non-Goals

- Passkey confirmation of approvals (PRD-006).
- Agent tokens (PRD-004).
- Webhook signatures (PRD-013).

## Functional Requirements

- **FR-001**: The service MUST authenticate people through single sign-on and reject unauthenticated REST requests with HTTP 401.
- **FR-002**: The service MUST assign each member of a project one or more roles (administrator, approver, developer) and reject an operation outside those roles with HTTP 403.
- **FR-003**: The service MUST restrict every read and write to projects the caller belongs to, and answer for another project's resource exactly as for a missing one.
- **FR-004**: Any authenticated person MUST be able to create a project and becomes its first administrator; a project administrator MUST be able to set its members and whether it requires a second approver (DEC-016).
- **FR-005**: The service MUST write an audit event for every state change, with actor, project, action, target, time and trace ID, and MUST offer no operation that edits or deletes an event before its retention ends.

## Non-Functional Requirements

- **NFR-001**: At p95, project reads and writes MUST complete within 500 ms (DEC-013 K38).
- **NFR-002**: At least 99.5% of requests over 30 days MUST finish without a server error (DEC-013 K38).
- **NFR-003**: Audit events MUST be kept for 365 days (DEC-013 K11 Q13f).

## Acceptance Criteria

- **AC-001** (Refs: FR-001): A request without valid credentials receives HTTP 401.
- **AC-002** (Refs: FR-002, FR-004): A developer's request to change project members receives HTTP 403; an administrator's succeeds.
- **AC-003** (Refs: FR-003, NFR-001): A member of project A who requests a project B resource receives HTTP 404.
- **AC-004** (Refs: FR-005, NFR-003): Creating a project produces one audit event, and the database role of the service cannot update or delete it.

## Rollout and Metrics

Ship behind the `factory.features.projects` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.projects.created` and `kbi.factory.access.denied`.

## Open Questions

None. DEC-016 resolved the identity provider (Keycloak, over OpenID Connect), the service name (`factory`) and who may create a project.
