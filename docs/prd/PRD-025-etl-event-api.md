---
id: PRD-025
title: Streaming and webhook API
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.11.0"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-010
  - DEC-013
  - DEC-032
  - DEC-031
tags:
  - consumers
---

# PRD-025: Streaming and webhook API

## Overview

Adds the `event-api` module: clients receive clean events live over server-sent events or as signed webhooks. Demonstrable outcome: a client that loses its connection continues without a gap, and a webhook receiver that is down gets its events later.

Depends on: PRD-019 and PRD-015.

## Problem Statement

Consumers that need live data would otherwise need direct access to Kafka. Outgoing webhooks also let a subscriber point the service at an internal address.

## Goals

- Deliver live events without giving access to Kafka.
- Let consumers verify where an event came from.
- Keep one unresponsive consumer from affecting the others.

## Non-Goals

- Receiving webhooks (PRD-018).
- Delivery exactly once: consumers deduplicate by event ID.

## Functional Requirements

- **FR-001**: The API MUST stream the clean events of the datasets in the caller's scopes as server-sent events.
- **FR-002**: A client that reconnects with `Last-Event-ID` MUST continue after that event, or receive HTTP 410 when it is no longer retained.
- **FR-003**: A client MUST be able to create, pause and delete a webhook subscription, which becomes active only after the receiver answers a challenge.
- **FR-004**: The API MUST deliver only to HTTPS addresses that resolve to public hosts, and MUST check the address again at each delivery and follow no redirect.
- **FR-005**: Each webhook MUST carry the event ID, a timestamp and an HMAC signature, and its secret MUST be rotatable with both secrets valid during the change.
- **FR-006**: The API MUST retry a failed delivery with growing delays, and pause the subscription and tell its owner when the attempts are used up.
- **FR-007**: A client that does not keep up MUST be disconnected, and MUST NOT delay other clients.

## Non-Functional Requirements

- **NFR-001**: With 200 connected clients, a clean event MUST be delivered within 2 seconds at p95.
- **NFR-002**: A delivery attempt MUST time out after 5 seconds, with at most 8 attempts within 24 hours.
- **NFR-003**: A client MUST be disconnected when 1,000 events wait for it.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001): 200 clients receive an event of their dataset within 2 seconds at p95 and none of another dataset.
- **AC-002** (Refs: FR-002): A client that reconnects after 100 events receives those 100 once.
- **AC-003** (Refs: FR-003, FR-004): A receiver that fails the challenge, a private address and a redirect to one each get no event.
- **AC-004** (Refs: FR-005): A receiver verifies signatures before, during and after a secret rotation.
- **AC-005** (Refs: FR-006, NFR-002): A receiver that is down for an hour receives every event, and after 8 failed attempts its subscription is paused.
- **AC-006** (Refs: FR-007, NFR-003): A client that stops reading is disconnected while another receives every event.

## Rollout and Metrics

Ship behind the `etl.features.event-api` feature flag, default off. Roll back by turning the flag off; subscriptions are kept and deliver nothing while it is off. Track `kbi.etl.event-api.delivered` and `kbi.etl.event-api.delivery-failed`.

## Open Questions

None. DEC-030 resolved that no consumer exists yet, so this milestone is built after PRD-026. DEC-031 resolved that it is approved as written and tested with stand-in clients. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
