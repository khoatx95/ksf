---
id: PRD-018
title: Event ingestion and schema registry
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.4.0"
security_impact: true
data_classification: confidential
capabilities:
  - rate-limiting
rate_limit:
  requests_per_minute: 600
  key: api-key
  scope: per-instance
  proxy_trust: none
related_decisions:
  - DEC-010
  - DEC-011
  - DEC-013
  - DEC-032
  - DEC-030
  - DEC-031
tags:
  - ingestion
---

# PRD-018: Event ingestion and schema registry

## Overview

Adds the `event-ingest` module for webhooks, clickstream and MQTT, the raw topics and the schema registry. Demonstrable outcome: a signed webhook is accepted and readable in its raw topic, and a forged one changes nothing.

Depends on: PRD-015.

## Problem Statement

Event senders do not wait and often do not send twice. An event that is acknowledged before it is durable is lost for good, and an unverified endpoint lets anyone write into the pipeline.

## Goals

- Accept events only from known senders.
- Acknowledge an event only once it is durable.
- Agree on a schema for every topic before data flows.

## Non-Goals

- Validation of the event body, deduplication and enrichment (PRD-019).
- Database changes and partner streams (PRD-020).

## Functional Requirements

- **FR-001**: The service MUST accept a webhook only with a valid signature and a timestamp within 5 minutes, and answer HTTP 401 otherwise.
- **FR-002**: The service MUST accept clickstream events in batches from clients that present a registered key, and answer HTTP 413 above the size limit.
- **FR-003**: The service MUST subscribe to registered MQTT topics with quality of service 1 and acknowledge a message only after Kafka confirms it.
- **FR-004**: The service MUST answer HTTP 202 only after all in-sync Kafka replicas confirm the event, and HTTP 503 with `Retry-After` when they do not.
- **FR-005**: The service MUST write events unchanged to `etl.raw-<dataset>.v1`, keyed by the ordering key of the source, with the source, receipt time and trace ID as headers.
- **FR-006**: Each topic MUST have a schema in the schema registry, and a change that breaks its readers MUST fail in CI.
- **FR-007**: The service MUST limit each client key to its request rate and answer HTTP 429 with `Retry-After` above it.

## Non-Functional Requirements

- **NFR-001**: At 500 requests per second, ingestion MUST answer within 200 ms at p95.
- **NFR-002**: Restarting one broker or one instance MUST lose 0 acknowledged events.
- **NFR-003**: A request body MUST be at most 1 MB, and raw topics MUST keep events for 3 days (DEC-030 Q6).

## Acceptance Criteria

- **AC-001** (Refs: FR-001): A forged signature and a replayed request 6 minutes old each receive HTTP 401 and write no event.
- **AC-002** (Refs: FR-002, NFR-003): A batch of 100 clickstream events is stored, and a 2 MB body receives HTTP 413.
- **AC-003** (Refs: FR-003): An MQTT message received while Kafka is down is delivered again and stored after Kafka returns.
- **AC-004** (Refs: FR-004, NFR-001, NFR-002): Every event answered with HTTP 202 during a broker restart is readable afterward.
- **AC-005** (Refs: FR-005): Events with the same ordering key are in one partition, in the order received.
- **AC-006** (Refs: FR-006): Removing a required field from a schema fails the CI check.
- **AC-007** (Refs: FR-007): Request 601 of one client key within a minute receives HTTP 429, and another key is unaffected.

## Rollout and Metrics

Ship behind the `etl.features.event-ingestion` feature flag, default off. Roll back by turning the flag off; events already in Kafka stay until their retention ends. Track `kbi.etl.events.received` and `kbi.etl.events.rejected`.

## Open Questions

None. DEC-032 resolved the payload format (JSON Schema) and the registry (Apicurio Registry). DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
