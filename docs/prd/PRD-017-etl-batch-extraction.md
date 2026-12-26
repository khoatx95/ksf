---
id: PRD-017
title: Batch extraction from APIs
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.3.0"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
  - DEC-017
  - DEC-032
  - DEC-031
tags:
  - ingestion
---

# PRD-017: Batch extraction from APIs

## Overview

Adds the `batch-extractor` module: it pulls REST, GraphQL and SaaS APIs and writes the records to the lake, changed only by masking personal data. Demonstrable outcome: a scheduled run extracts only what changed since the last run, and a run killed halfway loses and repeats nothing.

Depends on: PRD-016.

## Problem Statement

APIs page, throttle and fail halfway. A naive extractor skips records, reads everything each time or gets the account blocked.

## Goals

- Land source records without reshaping them, so that every later step can be rebuilt from them.
- Read only what changed.
- Stay within the limits of each source.

## Non-Goals

- Cleaning or reshaping records (PRD-021).
- Writing back to a source.
- Sources that push events (PRD-018).

## Functional Requirements

- **FR-001**: The extractor MUST read REST and GraphQL sources with cursor, offset and link-header pagination, using an API key or OAuth 2.0 client credentials from Vault.
- **FR-002**: The extractor MUST request only records changed since the stored cursor, and MUST support a full read for sources that offer no change marker.
- **FR-003**: The extractor MUST write records as `raw/source=<name>/dt=<date>/run_id=<id>/part-NNNN.jsonl.gz`, and write `_manifest.json` last, with the part names, record counts, checksums and cursor range. Records MUST stay unchanged except for the masking of FR-008.
- **FR-004**: The extractor MUST save the cursor only after the manifest is stored, and a reader MUST ignore a run that has no manifest.
- **FR-005**: The extractor MUST check each record against the registered JSON Schema of its source and write failing records to a separate rejected part that the manifest counts.
- **FR-006**: The extractor MUST stay within the request rate registered for the source, honor `Retry-After`, and retry only reads.
- **FR-007**: The extractor MUST split a large source into partitions that run in parallel and restart independently.
- **FR-008**: Before a record is stored, the extractor MUST remove the fields that its source registers as personal data, and MUST mask account mentions and email addresses in the text fields registered for masking.

## Non-Functional Requirements

- **NFR-001**: A source of 1 million records of 1 KB MUST be extracted within 30 minutes when the source's own rate limit allows it.
- **NFR-002**: A run killed at any point MUST lead to 0 missing records after its restart.
- **NFR-003**: A part file MUST be at most 128 MB compressed.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001, NFR-003): The stub REST and GraphQL sources, with 1 million records, are extracted completely within 30 minutes.
- **AC-002** (Refs: FR-002): A second run after 10 changes extracts those 10 records.
- **AC-003** (Refs: FR-003, FR-004, NFR-002): Killing the extractor before the manifest leaves the cursor unchanged, and the restarted run stores every record.
- **AC-004** (Refs: FR-005): 3 invalid records in 100 land in the rejected part and the manifest reports both counts.
- **AC-005** (Refs: FR-006): A source that answers HTTP 429 with `Retry-After: 30` receives no request for 30 seconds.
- **AC-006** (Refs: FR-007): A failed partition restarts without reading the completed ones again.
- **AC-007** (Refs: FR-008): A stored GitHub issue has no author field, and a mention and an email address in its text are masked, also in the rejected part.

## Rollout and Metrics

Ship behind the `etl.features.batch-extraction` feature flag, default off. Roll back by turning the flag off; files already in the lake stay and the cursor keeps its last value. Track `kbi.etl.extractions.records` and `kbi.etl.extractions.rejected`.

## Open Questions

None. DEC-032 resolved the first API (the issues of one active public GitHub repository, with personal data masked before storage). Stub sources prove the volume of NFR-001. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
