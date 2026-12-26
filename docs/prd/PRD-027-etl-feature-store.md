---
id: PRD-027
title: Feature store
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.13.0"
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-013
  - DEC-030
  - DEC-031
tags:
  - ai-data
---

# PRD-027: Feature store

## Overview

Adds the `feature-service` module: one definition of each model input, with history for training and current values for predictions. Demonstrable outcome: a training set contains only values known at each point in time, and the online value matches it.

Depends on: PRD-021, PRD-023 and PRD-019.

## Problem Statement

Models fail quietly when training and prediction calculate an input differently, or when a training set contains values from the future.

## Goals

- Define each feature once, for training and prediction.
- Prevent values from the future in training sets.
- Serve current values with low latency.

## Non-Goals

- Training models (PRD-028).
- Serving models (PRD-028).

## Functional Requirements

- **FR-001**: Each feature MUST be defined in a reviewed file with its entity, type, owner, source, calculation and maximum age.
- **FR-002**: The service MUST build training sets with, for each row, only feature values known at the time of that row.
- **FR-003**: Each training set MUST be stored as a snapshot with the feature and table versions it used, and reading it again MUST give the same rows until retention or an erasure removes some.
- **FR-004**: The service MUST load the online store from the offline store and from clean topics, and the value with the later event time MUST win.
- **FR-005**: The lookup API MUST return the features of up to 100 entities in a request, each with its event time.
- **FR-006**: The lookup API MUST mark a missing or too old value and MUST NOT replace it with a default.
- **FR-007**: The service MUST compare online and offline values daily and alert above the mismatch limit.
- **FR-008**: Retention and erasure (PRD-023) MUST cover the offline store, the online store and the training set snapshots.

## Non-Functional Requirements

- **NFR-001**: A lookup of 50 features for 1 entity MUST complete within 50 ms at p95.
- **NFR-002**: A streamed feature MUST be available within 10 seconds of its clean event at p95.
- **NFR-003**: At most 0.1% of compared values MUST differ between the stores.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A training set for a past date contains no value with a later event time.
- **AC-002** (Refs: FR-003): A training set read again after its table versions have expired is identical.
- **AC-003** (Refs: FR-004, NFR-002): An older batch value does not replace a newer streamed one, which is available within 10 seconds.
- **AC-004** (Refs: FR-005, FR-006, NFR-001): A lookup returns 50 features within 50 ms at p95 and marks the one that is too old.
- **AC-005** (Refs: FR-007, NFR-003): A changed calculation in one store raises an alert.
- **AC-006** (Refs: FR-008): An erased person has no value in either store or in a training set snapshot.

## Rollout and Metrics

Ship behind the `etl.features.feature-store` feature flag, default off. Roll back by turning the flag off; the online store can be rebuilt from the offline store. Track `kbi.etl.features.lookups` and `kbi.etl.features.stale`.

## Open Questions

None. DEC-030 resolved the first model: it predicts how long a GitHub issue stays open, from the issues that PRD-017 collects. DEC-031 resolved that training sets are stored as snapshots. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
