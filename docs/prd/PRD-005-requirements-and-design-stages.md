---
id: PRD-005
title: Requirements analysis and design submissions
service: control-plane
status: draft
owner: "@khoatx95"
security_impact: true
data_classification: confidential
capabilities:
  - idempotency
related_decisions:
  - DEC-013
tags:
  - pipeline
---

# PRD-005: Requirements analysis and design submissions

## Overview

Adds pipeline steps 1 and 2: the agent submits a requirements spec and then a design, which the factory checks on arrival. Demonstrable outcome: from a plain-language input, an agent produces a validated spec, API contract and database schema.

Depends on: PRD-004.

## Problem Statement

Code generated from free text drifts from intent. A structured spec with numbered rules gives people something to review and gives tests something to cite.

## Goals

- Capture entities, numbered business rules, use cases, assumptions and open questions.
- Capture an API contract and a database schema.
- Refuse malformed submissions immediately and accept resends safely.

## Non-Goals

- Human approval (PRD-006).
- Code generation (PRD-008).

## Functional Requirements

- **FR-001**: `submit_spec` MUST accept entities, numbered rules, use cases, assumptions and open questions, and store them as a new spec version.
- **FR-002**: `submit_design` MUST accept an OpenAPI contract and a database schema tied to one spec version.
- **FR-003**: The service MUST validate each submission on arrival and return every error with its location, without changing run state when validation fails.
- **FR-004**: A submission repeated with the same request ID MUST return the first result without storing a second version.
- **FR-005**: Only the claim holder MUST be able to submit.

## Non-Functional Requirements

- **NFR-001**: Validation of a 1 MiB submission MUST answer within 5 seconds at p95.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A valid spec followed by a valid design moves the run to waiting for approval.
- **AC-002** (Refs: FR-003, NFR-001): A design with an invalid OpenAPI document returns the error location, and the run still waits for a design.
- **AC-003** (Refs: FR-004): Sending the same request twice stores one version.
- **AC-004** (Refs: FR-005): A submission from an agent without the claim is refused.

## Rollout and Metrics

Ship behind the `control-plane.features.design-stages` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.control-plane.submissions.accepted` and `kbi.control-plane.submissions.rejected`.

## Open Questions

- What form does the database schema take: SQL migration files or a neutral model?
- Do unanswered open questions in a spec block design approval, or are they only shown to the approver?
