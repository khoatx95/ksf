---
id: PRD-007
title: Template library and project scaffolding
service: control-plane
status: draft
owner: "@khoatx95"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
---

# PRD-007: Template library and project scaffolding

## Overview

Adds pipeline step 3 for new projects: an approved starter, locked build and CI files, and API tests derived from the approved contract. Demonstrable outcome: an approved design becomes a project that compiles and whose API tests fail because no behavior exists yet.

Depends on: PRD-006.

## Problem Statement

If the agent can edit the build, the CI file or the contract tests, it can make any check pass.

## Goals

- Start every new product from a reviewed starter.
- Lock the files that define how the product is judged.

## Non-Goals

- Existing repositories and returns from `main` (PRD-014).
- Running the build (PRD-009).

## Functional Requirements

- **FR-001**: The service MUST keep a library of approved starters, each with a version, and fix the starter version for the whole run.
- **FR-002**: For a new project the service MUST create a standalone Spring Boot backend from the starter with controllers, services, JPA persistence, add-only Flyway migrations, security, JUnit tests, a Dockerfile and a CI file.
- **FR-003**: The service MUST generate API tests from the approved contract and mark them, the build files, the Dockerfile and the CI file as locked.
- **FR-004**: The CI file in a starter MUST give pull request checks no deployment secrets.
- **FR-005**: `get_task` and `read_files` MUST expose the scaffolded files, the locked list and the coding rules.

## Non-Functional Requirements

- **NFR-001**: Scaffolding MUST finish within 60 seconds at p95.
- **NFR-002**: The same design and starter version MUST produce byte-identical locked files in 100% of reruns.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-002): Publishing a new starter version during a run does not change that run's files.
- **AC-002** (Refs: FR-002, NFR-001): The scaffold of the sample design compiles.
- **AC-003** (Refs: FR-003): Each contract operation has at least one generated API test listed as locked.
- **AC-004** (Refs: FR-004): The pull request workflow references no deployment secret.
- **AC-005** (Refs: FR-005): The agent reads the locked list before writing code.

## Rollout and Metrics

Ship behind the `control-plane.features.scaffolding` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.control-plane.scaffolds.created`.

## Open Questions

- Must generated products follow this repository's standards and checks, or a separate, smaller set owned by the starter?
- Who approves a new starter version?
