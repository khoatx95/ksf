---
id: PRD-028
title: Online inference API
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.14.0"
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-013
  - DEC-030
  - DEC-031
tags:
  - ai-data
---

# PRD-028: Online inference API

## Overview

Adds the `inference-api` module and a training job for the first model: applications get predictions from an approved model version. Demonstrable outcome: a prediction states its model version, and returning to the previous version takes one change.

Depends on: PRD-027.

## Problem Statement

A model in a notebook helps nobody, and a model in production without version, monitoring or a way back is a risk that nobody sees.

## Goals

- Serve only approved model versions.
- Make each prediction traceable.
- Return to an earlier version within minutes.

## Non-Goals

- Batch scoring, and a general training platform: only the first model is trained here.
- Large language models (PRD-030).

## Functional Requirements

- **FR-001**: The API MUST serve only model versions marked as approved in the model registry, and the checksum of a model file MUST be checked before the MLflow endpoint loads it.
- **FR-002**: The API MUST accept an entity ID, read its features from PRD-027, call the MLflow endpoint of the model and return the prediction with the model and feature versions.
- **FR-003**: The API MUST answer HTTP 503 when a required feature is missing, too old or unavailable, or when the MLflow endpoint fails or does not answer in time, and MUST NOT predict from a default.
- **FR-004**: An operator MUST be able to send a share of requests to a new version and return all requests to the previous one.
- **FR-005**: The API MUST publish each prediction as an event with its versions and features, without direct identifiers, for monitoring.
- **FR-006**: The service MUST alert when the distribution of features or predictions leaves the limits recorded with the model.
- **FR-007**: A caller MUST have the scope of the model it asks.
- **FR-008**: A training job that the orchestrator starts MUST train the first model from a training set of PRD-027 and register it in MLflow with its training set, checksum and error on issues opened later than the training rows. The new version MUST stay unapproved until an operator approves it.

## Non-Functional Requirements

- **NFR-001**: A prediction MUST complete within 100 ms at p95, feature lookup and the call to the MLflow endpoint included.
- **NFR-002**: Returning to the previous version MUST take effect within 5 minutes.
- **NFR-003**: 99.5% of requests over 30 days MUST finish without a server error (DEC-013 K38).

## Acceptance Criteria

- **AC-001** (Refs: FR-001): An unapproved version and a file with a wrong checksum are not loaded, and the current version continues.
- **AC-002** (Refs: FR-002, FR-007, NFR-001): A caller with the scope gets a prediction with its versions within 100 ms at p95, and one without it receives HTTP 403.
- **AC-003** (Refs: FR-003, NFR-003): A feature that is too old and an MLflow endpoint that does not answer each lead to HTTP 503 and no prediction.
- **AC-004** (Refs: FR-004, NFR-002): 10% of requests reach the new version, and all return to the previous one within 5 minutes.
- **AC-005** (Refs: FR-005, FR-006): Shifted input data raises an alert, and the events contain no direct identifier.
- **AC-006** (Refs: FR-008): A training run registers an unapproved version that names its training set, checksum and error, and that version serves requests only after an operator approves it.

## Rollout and Metrics

Ship behind the `etl.features.online-inference` feature flag, default off. Roll back by turning the flag off; callers then receive HTTP 404, so each caller needs its own behavior without predictions. Track `kbi.etl.inference.predictions` and `kbi.etl.inference.unavailable`.

## Open Questions

None. DEC-030 resolved that the module calls an MLflow endpoint and does not run models itself. DEC-031 resolved that this milestone trains the first model, which predicts how long a GitHub issue stays open. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
