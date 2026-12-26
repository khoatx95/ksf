---
id: PRD-030
title: Retrieval service and MCP server
service: etl
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-26"
target_release: "0.16.0"
security_impact: true
data_classification: restricted
capabilities:
  - rate-limiting
rate_limit:
  requests_per_minute: 60
  key: account-id
  scope: per-instance
  proxy_trust: none
related_decisions:
  - DEC-013
  - DEC-020
  - DEC-030
  - DEC-031
tags:
  - ai-data
---

# PRD-030: Retrieval service and MCP server

## Overview

Adds the `rag-service` module: chat applications and agents find passages with their sources over REST and MCP. Demonstrable outcome: an agent answers a question with cited passages, and a person without access to a document never receives its text.

Depends on: PRD-029.

## Problem Statement

A language model without the organization's documents invents answers. With them, it can reveal text the person is not allowed to read, or follow instructions that someone hid in a document.

## Goals

- Return relevant passages with their sources.
- Apply the access rights of the person who asks.
- Measure retrieval quality before each release.

## Non-Goals

- Generating answers: the calling application does that (DEC-030 Q4).
- A chat interface.
- Actions that change data.

## Functional Requirements

- **FR-001**: The service MUST combine keyword and vector search and rank the results with a reranker.
- **FR-002**: The service MUST remove chunks the caller may not read before ranking, using the groups in the caller's token.
- **FR-003**: Each passage MUST be returned with its document, version, position and score, and a search without a passage above the score limit MUST return an empty result.
- **FR-004**: The MCP server MUST offer the search as read-only tools, and prompts for cited answers, to agents that authenticate through Keycloak on behalf of a person.
- **FR-005**: A cached result MUST be reused only for callers with the same access rights, and MUST be dropped when one of its documents changes.
- **FR-006**: The service MUST label retrieved text as untrusted content, and MUST limit the length of a question and the number of passages.
- **FR-007**: A release MUST pass an evaluation on a reviewed set of questions, and fail when quality falls below its limit.
- **FR-008**: The service MUST record a trace of each search with the chunk IDs and scores, without the text of the question or the passages.

## Non-Functional Requirements

- **NFR-001**: A search MUST complete within 800 ms at p95.
- **NFR-002**: The evaluation set MUST hold at least 100 questions, and the expected passage MUST be among the first 10 results for at least 85% of them.
- **NFR-003**: A question MUST be at most 2,000 characters, and a result MUST hold at most 20 passages.
- **NFR-004**: Each caller MUST be limited to 60 searches per minute.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-003, NFR-001): A question that shares no word with the right passage finds it within 800 ms at p95, with its source.
- **AC-002** (Refs: FR-002, FR-005): Two people with different rights ask the same question over synthetic documents of different groups, and neither receives a passage of the other, also from the cache.
- **AC-003** (Refs: FR-003): A question outside all documents returns an empty result.
- **AC-004** (Refs: FR-004, NFR-004): An agent lists the tools, searches on behalf of a person and is limited after 60 searches in a minute.
- **AC-005** (Refs: FR-006, NFR-003): A passage that contains an instruction is returned labeled as untrusted, and a question of 2,001 characters is refused.
- **AC-006** (Refs: FR-007, NFR-002): A change that lowers the result to 80% fails the release.
- **AC-007** (Refs: FR-008): A trace names the chunks and contains no question text.

## Rollout and Metrics

Ship behind the `etl.features.rag-serving` feature flag, default off. Roll back by turning the flag off; the index of PRD-029 stays. Track `kbi.etl.rag.searches` and `kbi.etl.rag.empty-results`.

## Open Questions

None. DEC-030 resolved that Claude drafts the 100 evaluation questions with their expected passages, and that the owner reviews all of them before they count. DEC-031 resolved that GitHub issues have one reader group and that synthetic documents test the separation of groups. DEC-031 also resolved how limits on volume and speed are tested: at the volume that the development machine sustains, with the full volume reported as unverified.
