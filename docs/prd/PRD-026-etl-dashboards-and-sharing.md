---
id: PRD-026
title: Dashboards, analytics and data sharing
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.12.0"
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-013
  - DEC-032
  - DEC-030
  - DEC-031
tags:
  - consumers
---

# PRD-026: Dashboards, analytics and data sharing

## Overview

Connects business intelligence tools, notebooks, live boards and external partners to the published data. Demonstrable outcome: a dashboard and a notebook show the same figure, and a partner's access ends when its share expires.

Depends on: PRD-019, PRD-022, PRD-023 and PRD-024.

## Problem Statement

When each tool defines its own metrics, two dashboards disagree. When data is shared by file, nobody knows who still has a copy.

## Goals

- Define each metric once.
- Let analysts explore without risk to production data or budget.
- Share data with partners under an expiry date and an audit trail.

## Non-Goals

- Building the dashboards of each team.
- Selling data on a marketplace, which needs its own PRD.
- Snowflake shares: they wait for an account (DEC-032 Q3).

## Functional Requirements

- **FR-001**: Business metrics MUST be defined once, in reviewed files of the dbt project, and used by dashboards and notebooks.
- **FR-002**: Metabase MUST authenticate people against the LDAP directory that Keycloak also uses, and read only `marts`.
- **FR-003**: Live boards MUST read the clean topics through a read-only consumer and show the age of their data.
- **FR-004**: Analysts MUST have their own workspace schema with its own limits on query time and storage, and MUST NOT be able to write elsewhere.
- **FR-005**: A share MUST be a reviewed file that names the recipient, the tables, the purpose and the expiry date, and is applied by the service as dataset scopes of the recipient's data API client (PRD-024).
- **FR-006**: A share MUST contain only published tables without restricted columns, and MUST end on its expiry date or when it is revoked.
- **FR-007**: Access by recipients MUST be logged and visible to the owner of the dataset.

## Non-Functional Requirements

- **NFR-001**: A live board MUST show an event within 10 seconds at p95.
- **NFR-002**: A revoked share MUST stop working within 1 hour.
- **NFR-003**: A share MUST last at most 365 days before it is reviewed again.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-002): The same metric read from a dashboard and a notebook is equal, the dashboard role cannot read `raw`, and a person disabled in the directory can sign in to neither Metabase nor Keycloak.
- **AC-002** (Refs: FR-003, NFR-001): An event appears on the live board within 10 seconds, with the age of the data.
- **AC-003** (Refs: FR-004): A query that exceeds a workspace limit is stopped, and marts continue to refresh.
- **AC-004** (Refs: FR-005, FR-006, NFR-003): A share with a restricted column or without an expiry date within 365 days fails CI.
- **AC-005** (Refs: FR-006, FR-007, NFR-002): A recipient's request is logged, and fails within 1 hour after the share is revoked.

## Rollout and Metrics

Ship behind the `etl.features.dashboards-and-sharing` feature flag, default off. Roll back by turning the flag off; shares end as well, because the service removes them. Track `kbi.etl.shares.active` and `kbi.etl.shares.revoked`.

## Open Questions

None. DEC-030 resolved the dashboard tool (Metabase, with authentication through LDAP) and that partners receive data through the data API, with a pretend partner first. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
