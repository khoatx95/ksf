---
id: PRD-029
title: Embedding pipeline and vector store
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.15.0"
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-013
  - DEC-030
  - DEC-031
tags:
  - ai-data
---

# PRD-029: Embedding pipeline and vector store

## Overview

Adds the `embedding-pipeline` module: it splits documents into chunks, calculates their embeddings and keeps the vector store in step with the source. Demonstrable outcome: a changed document is searchable by its new text within minutes, and a deleted one is gone.

Depends on: PRD-021 and PRD-023.

## Problem Statement

Search over documents is only as good as its index. An index that keeps deleted text, or loses who may read a document, leaks information.

## Goals

- Keep the vector store in step with its documents.
- Carry access rights with every chunk.
- Pay for an embedding only when the text changed.

## Non-Goals

- Answering searches (PRD-030).
- Extracting text from scanned images.

## Functional Requirements

- **FR-001**: The pipeline MUST read documents that were added, changed or deleted since its last run, from the change feed of the lakehouse or warehouse.
- **FR-002**: The pipeline MUST split each document into chunks with IDs that stay the same when the document is processed again.
- **FR-003**: The pipeline MUST calculate an embedding only for a chunk whose text or model changed.
- **FR-004**: Each chunk MUST be stored with its document, version, position, classification and the groups that may read it. A document without access rights of its own MUST take the reader groups registered for its dataset, and MUST NOT be indexed when there are none.
- **FR-005**: A changed access right MUST be updated without calculating embeddings again, and a deleted document MUST be removed.
- **FR-006**: A new embedding model MUST fill a new index beside the current one, and searches MUST move to it in one step.
- **FR-007**: Text of a dataset MUST go to an external embedding provider only when that dataset is on the list of allowed datasets.
- **FR-008**: The pipeline MUST stop at its monthly cost limit and alert at 80% of it.

## Non-Functional Requirements

- **NFR-001**: A change MUST be searchable within 15 minutes at p95, a deletion and a changed access right included.
- **NFR-002**: Processing unchanged documents again MUST calculate 0 embeddings.
- **NFR-003**: The pipeline MUST process 100,000 chunks within 2 hours.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002, FR-003, NFR-002): Changing one paragraph calculates embeddings only for its chunks, and a second run calculates none.
- **AC-002** (Refs: FR-004, FR-005, NFR-001): A deleted document and a removed reader are reflected within 15 minutes, a GitHub issue carries the reader group of its dataset, and a document without its own or its dataset's groups is not indexed.
- **AC-003** (Refs: FR-006, NFR-003): Searches continue on the old index while the new one is filled with 100,000 chunks, and then use the new one.
- **AC-004** (Refs: FR-007): No request to an external provider contains text of a dataset outside the list.
- **AC-005** (Refs: FR-008): The run stops at the test limit and continues from there after the limit is raised.

## Rollout and Metrics

Ship behind the `etl.features.embedding-pipeline` feature flag, default off. Roll back by turning the flag off; the index stays readable but is no longer updated, which the freshness alert reports. Track `kbi.etl.embeddings.calculated` and `kbi.etl.embeddings.backlog`.

## Open Questions

None. DEC-030 resolved the first documents: the masked text of the GitHub issues that PRD-017 collects. The first language is English. DEC-031 resolved that all GitHub issues share one reader group. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
