---
id: PRD-000
title: Template Feature Specification
service: orders
status: approved
owner: "@team-platform"
reviewers:
  - "@eng-lead"
  - "@security-lead"
approvers:
  - "@product-lead"
approved_at: "2026-12-16"
target_release: "1.0.0"
security_impact: false
data_classification: internal
related_decisions:
  - DEC-001
tags:
  - template
---

# PRD-000: Template Feature Specification

## Overview

This template defines the required structure, requirement identifiers, acceptance criteria, and
embedded specification blocks for Markdown PRDs in this repository. Copy this file to
`docs/prd/PRD-NNN-short-slug.md` and replace the sample content with the feature specification.

```mermaid
flowchart LR
  User["User"] --> API["Order API"]
  API --> Store["Order Store"]
```

## Problem Statement

Without a standardized PRD format, requirements omit measurable targets, leave edge cases
unverified, and cannot be traced to acceptance criteria or contracts.

## Goals

- Establish a deterministic structure for functional and non-functional requirements.
- Trace every functional requirement to at least one verifiable acceptance criterion.
- Validate embedded diagrams, behavioral scenarios, and API contracts automatically on every commit.

## Non-Goals

- Replacing architectural decision records stored under [knowledge/decisions](../../knowledge/decisions/README.md).
- Tracking sprint-level implementation tasks or individual pull requests.

## Functional Requirements

- **FR-001**: The service MUST validate every incoming cancellation request against the caller identity and return HTTP 403 when the caller does not own the order.
- **FR-002**: The service MUST transition an unpaid order to `CANCELLED` within a single database transaction and record an audit entry.

## Non-Functional Requirements

- **NFR-001**: Order cancellation endpoint latency at p95 MUST remain at or below 200ms under 250 requests per second.
- **NFR-002**: Cancellation persistence availability MUST remain at or above 99.9% measured over a 30-day rolling window.

## Acceptance Criteria

- **AC-001** (Refs: FR-001): An unauthorized caller receives HTTP 403 and the order state remains unchanged.
- **AC-002** (Refs: FR-002, NFR-001): An authorized owner cancels an unpaid order within 200ms at p95 and an audit entry is persisted.

```gherkin
Feature: Order cancellation

  Scenario: Owner cancels an unpaid order
    Given an unpaid order owned by user "alice"
    When user "alice" submits a cancellation request
    Then the response status is 200
    And the order status is "CANCELLED"
```

## Rollout and Metrics

Deploy behind the `orders.features.cancellation-enabled` feature flag, ramp from 10% to 100% of traffic over
48 hours, and trigger an immediate feature-flag rollback if HTTP 5xx error rate exceeds 0.5% for
5 consecutive minutes. Track `kbi.orders.cancellations.total`, p95 latency, and audit log completeness.

## Open Questions

None.
