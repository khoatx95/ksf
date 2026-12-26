---
id: PRD-022
title: Warehouse and dbt marts
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.8.0"
security_impact: true
data_classification: restricted
related_decisions:
  - DEC-013
  - DEC-032
  - DEC-030
  - DEC-031
tags:
  - warehouse
---

# PRD-022: Warehouse and dbt marts

## Overview

Adds a PostgreSQL warehouse, the sink that loads clean topics into it, and the dbt project that builds staging, intermediate and mart models. Demonstrable outcome: a clean event reaches the warehouse within a minute and changes a mart after the next dbt run.

Depends on: PRD-019 and PRD-021.

## Problem Statement

Analysts need stable, documented tables that answer business questions. Without tested models, each report repeats its own joins, and a runaway query or a full disk stops everyone's work.

## Goals

- Give analysts one tested set of marts.
- Publish a mart only when its tests pass.
- Keep the load and size of the warehouse bounded.

## Non-Goals

- Dashboards and sharing (PRD-026).
- Snowflake: a later PRD adds it when an account with a credit limit exists (DEC-032 Q3).
- A second copy of the lakehouse transforms: the warehouse reads their results.

## Functional Requirements

- **FR-001**: The sink MUST load clean topics into the `raw` schema, and a repeated event MUST NOT create a second row in staging.
- **FR-002**: The warehouse MUST load the gold tables it needs from the lakehouse, and a mart that needs rows older than the 30 days kept in `raw` MUST read them from gold tables.
- **FR-003**: The dbt project MUST build the `staging`, `intermediate` and `marts` schemas, run as a container job that the orchestrator starts.
- **FR-004**: A mart MUST be replaced only after its dbt tests pass; otherwise its previous version stays readable.
- **FR-005**: Each mart MUST have an owner, a description of each column, a uniqueness test and a freshness limit.
- **FR-006**: Each component MUST use its own PostgreSQL role: the sink writes only `raw`, dbt writes only its schemas, and readers read only `marts`.
- **FR-007**: Reader roles MUST have a limit on query time and connections, and the service MUST alert when the warehouse reaches 80% of its disk limit.

## Non-Functional Requirements

- **NFR-001**: A clean event MUST be in `raw` within 60 seconds at p95.
- **NFR-002**: A full dbt run MUST finish within 30 minutes and run each hour.
- **NFR-003**: A reader query MUST be stopped after 60 seconds, and a reader role MUST hold at most 20 connections.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001): An event sent twice reaches `raw` within 60 seconds and gives one staging row.
- **AC-002** (Refs: FR-002, FR-003, NFR-002): The hourly run loads gold tables and builds all marts within 30 minutes.
- **AC-003** (Refs: FR-004): A failing uniqueness test leaves the previous mart in place and raises an alert.
- **AC-004** (Refs: FR-005): CI fails for a mart without an owner, a column description or a freshness limit.
- **AC-005** (Refs: FR-006): The reader role receives an error on `raw`, and the sink role on `marts`.
- **AC-006** (Refs: FR-007, NFR-003): A reader query of 61 seconds is stopped, connection 21 of a reader role is refused, and filling the test disk limit to 80% raises an alert.

## Rollout and Metrics

Ship behind the `etl.features.warehouse` feature flag, default off. Roll back by turning the flag off; the marts keep their last published version. Track `kbi.etl.warehouse.rows-loaded` and `kbi.etl.warehouse.dbt-runs`.

## Open Questions

None. DEC-032 resolved that the marts are built in PostgreSQL first and that Snowflake follows in a later PRD. DEC-031 resolved that the `raw` schema keeps rows for 30 days, which the retention job of PRD-023 applies. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
