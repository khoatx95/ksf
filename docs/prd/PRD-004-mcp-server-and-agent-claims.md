---
id: PRD-004
title: MCP server, agent tokens and claims
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.4.0"
security_impact: true
data_classification: confidential
capabilities:
  - rate-limiting
rate_limit:
  requests_per_minute: 120
  key: client-ip
  scope: per-instance
  proxy_trust: none
related_decisions:
  - DEC-013
  - DEC-020
tags:
  - mcp
---

# PRD-004: MCP server, agent tokens and claims

## Overview

Exposes the factory to any MCP client with short-lived project tokens from Keycloak and expiring task claims. Demonstrable outcome: an off-the-shelf agent starts a run, claims its task, reads the input and reports a problem, which pauses the run.

Depends on: PRD-003.

## Problem Statement

The user's agent does the thinking and runs outside the factory. It needs a narrow, safe interface, and two agents cannot be allowed to work on the same task.

## Goals

- Let an MCP-capable agent that accepts a pre-registered client ID drive a run with its own model and
  API key.
- Apply the same access checks as REST.
- Give one agent at a time the right to submit.

## Non-Goals

- Submitting a spec, design or code (PRD-005, PRD-008).
- Any agent capability to approve or publish.
- Running or paying for a model inside the factory.

## Functional Requirements

- **FR-001**: The service MUST provide a stateless MCP server (Spring AI, protocol revision 2026-07-28)
  with the tools `start_run`, `get_task`, `read_files`, `get_report` and `report_problem`.
- **FR-002**: An agent MUST obtain its token from Keycloak through the OAuth 2.0 authorization code flow
  with PKCE, using one pre-registered public client. A token MUST be bound to one project the person
  belongs to, expire, and be renewable and revocable. Dynamic Client Registration MUST stay off.
- **FR-003**: Every MCP call MUST pass the same role and project isolation checks as the REST API.
- **FR-004**: A task claim MUST expire without agent activity, and each call by the holder MUST renew it.
- **FR-005**: A member with permission MUST be able to release a claim that is stuck.
- **FR-006**: `report_problem` MUST pause the run and record the agent's description for a person.
- **FR-007**: Specs, the API contract, project files and coding rules MUST be readable both as MCP resources and through `read_files`.
- **FR-008**: Content of files and logs returned to an agent MUST be marked as data and not as instructions.
- **FR-009**: No MCP tool may approve, reject or publish.
- **FR-010**: The MCP server MUST publish OAuth 2.0 Protected Resource Metadata (RFC 9728).

## Non-Functional Requirements

- **NFR-001**: An agent token MUST expire within 60 minutes of issue.
- **NFR-002**: A claim MUST expire after 15 minutes without a call from its holder.
- **NFR-003**: The MCP endpoint MUST be limited to 120 requests per minute per client address, answering
  HTTP 429 with `Retry-After`. Keycloak's token endpoint keeps only its brute-force protection, which
  MUST be on (DEC-020).

## Acceptance Criteria

- **AC-001** (Refs: FR-001, FR-007): A reference MCP client lists the tools and reads the same spec through a resource and through `read_files`.
- **AC-002** (Refs: FR-002, FR-003, NFR-001): A client with the pre-registered ID obtains a token for one
  project; an expired token, one for another project and one bound to no project are refused.
- **AC-003** (Refs: FR-004, FR-005, NFR-002): A silent holder loses the claim after 15 minutes, another agent can take it, and a person can release it earlier.
- **AC-004** (Refs: FR-006, FR-009): `report_problem` pauses the run, and the tool list contains no approval or publish operation.
- **AC-005** (Refs: FR-008): A file containing instruction-like text is returned inside the data marking.
- **AC-006** (Refs: NFR-003): The 121st MCP request within one minute from one address receives HTTP 429.
- **AC-007** (Refs: FR-010): A client discovers Keycloak from the metadata of the MCP server.

## Rollout and Metrics

Ship behind the `factory.features.mcp` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.mcp.calls` and `kbi.factory.claims.expired`.

## Open Questions

None. DEC-020 resolved the MCP library (Spring AI), how an agent obtains its token (OAuth 2.0 through Keycloak with one pre-registered client), the binding of a token to one project and the request limit.
