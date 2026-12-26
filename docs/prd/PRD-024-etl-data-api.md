---
id: PRD-024
title: Data API over REST and GraphQL
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.10.0"
security_impact: true
data_classification: restricted
capabilities:
  - rate-limiting
rate_limit:
  requests_per_minute: 600
  key: account-id
  scope: per-instance
  proxy_trust: none
related_decisions:
  - DEC-013
  - DEC-030
  - DEC-031
tags:
  - consumers
---

# PRD-024: Data API over REST and GraphQL

## Overview

Adds the `data-api` module: applications read published marts and gold tables over REST and GraphQL. Demonstrable outcome: a client with access to one dataset reads it page by page and cannot see that another exists.

Depends on: PRD-022 and PRD-023.

## Problem Statement

Applications that connect straight to the warehouse depend on its table layout, share its credentials and can run queries of any cost.

## Goals

- Offer published data through a stable contract.
- Control access per dataset and column.
- Protect the store behind the API from expensive queries.

## Non-Goals

- Writing data.
- Free-form SQL.
- Feature lookups (PRD-027) and live events (PRD-025).

## Functional Requirements

- **FR-001**: The API MUST accept only OAuth 2.0 access tokens from Keycloak, and allow a dataset only when the token has its scope.
- **FR-002**: The API MUST answer for a dataset outside the caller's scopes exactly as for a missing one.
- **FR-003**: The API MUST serve only published marts and gold tables, through a read-only database role.
- **FR-004**: REST collections MUST use cursor pagination with `limit` and `cursor`, and filter only on fields that the contract lists.
- **FR-005**: GraphQL MUST reject a query above its depth or cost limit before running it.
- **FR-006**: The API MUST leave out columns classified as restricted unless the token has the scope for them.
- **FR-007**: Each response MUST state when its data was last refreshed.
- **FR-008**: The OpenAPI and GraphQL contracts MUST be in the repository, and a breaking change MUST fail in CI.

## Non-Functional Requirements

- **NFR-001**: At p95, a request MUST complete within 500 ms, and 99.5% of requests over 30 days MUST finish without a server error (DEC-013 K38).
- **NFR-002**: A page MUST hold at most 100 records, and a GraphQL query MUST be at most 8 levels deep.
- **NFR-003**: Each client MUST be limited to 600 requests per minute.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): A client without the scope of a dataset receives HTTP 404, as for a dataset that does not exist; one of the test clients is a partner.
- **AC-002** (Refs: FR-003, FR-004, NFR-001, NFR-002): A client reads 1,000 records in 10 pages, each within 500 ms at p95.
- **AC-003** (Refs: FR-005): A GraphQL query of 9 levels is rejected and reaches no database.
- **AC-004** (Refs: FR-006, FR-007): A restricted column is absent without its scope, and the response states its refresh time.
- **AC-005** (Refs: FR-008): Removing a response field fails the CI check.
- **AC-006** (Refs: FR-001, NFR-003): Request 601 within a minute receives HTTP 429 with `Retry-After`.

## Rollout and Metrics

Ship behind the `etl.features.data-api` feature flag, default off. Roll back by turning the flag off; the marts are unaffected. Track `kbi.etl.data-api.requests` and `kbi.etl.data-api.rejected`.

## Open Questions

None. DEC-030 resolved the first clients: internal applications and partners. A pretend partner with synthetic or masked data stands in for the first partner. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
