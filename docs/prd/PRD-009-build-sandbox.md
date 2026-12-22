---
id: PRD-009
title: Build sandbox, tests and reports
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.9.0"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
  - DEC-023
tags:
  - sandbox
---

# PRD-009: Build sandbox, tests and reports

## Overview

Adds pipeline step 5: the factory builds and tests submitted code in an isolated sandbox and returns a report the agent can act on. Demonstrable outcome: the agent fixes reported errors until the build and contract tests pass, or the run pauses.

Depends on: PRD-008.

## Problem Statement

The factory executes code that nobody has read yet. It needs isolation, and failures caused by the factory cannot be allowed to consume the agent's retries.

## Goals

- Run untrusted builds without access to secrets or the network beyond the library mirror.
- Judge behavior from outside the application.
- Give short, actionable reports.

## Non-Goals

- Static analysis and security scans (PRD-010).
- Running the customer's CI.

## Functional Requirements

- **FR-001**: Each build MUST run in a new container with no secrets, no Linux capabilities, a time
  limit and a throwaway database, then be destroyed. The container runtime MUST be configurable.
- **FR-002**: The sandbox MUST obtain libraries only from a read-only mirror, a Reposilite proxy of
  Maven Central limited to an approved list in the repository, which the operator extends by pull
  request. The factory MUST add the requested libraries to the build.
- **FR-003**: A library missing from the mirror MUST pause the run for a person.
- **FR-004**: The build MUST compile, run unit tests, apply database migrations and run the API tests from outside the application.
- **FR-005**: A failed build MUST return the run to the agent, and `get_report` MUST give errors first and the full log on request.
- **FR-006**: A sandbox outage MUST be retried without consuming an agent retry, and repeated outages MUST pause the run.
- **FR-007**: A separate service, `sandbox-runner`, MUST be the only one with access to the Docker
  socket. The factory and the build containers MUST NOT have it.

## Non-Functional Requirements

- **NFR-001**: A build MUST be stopped after 15 minutes.
- **NFR-002**: A build MUST have 0 network routes to any destination other than its throwaway database and the library mirror.
- **NFR-003**: An outage MUST be retried 3 times before the run pauses.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001): An endless test is stopped at 15 minutes and no sandbox resource remains.
- **AC-002** (Refs: FR-002, NFR-002): A test that opens an external connection fails, and no factory credential is readable inside the sandbox.
- **AC-003** (Refs: FR-003): Requesting a library absent from the mirror pauses the run and names the library.
- **AC-004** (Refs: FR-004, FR-005): A wrong response status fails an API test, and the report lists that error first.
- **AC-005** (Refs: FR-006, NFR-003): Three simulated outages pause the run with the agent retry count unchanged.
- **AC-006** (Refs: FR-007): Neither the factory container nor a build container can reach the Docker socket.

## Rollout and Metrics

Ship behind the `factory.features.sandbox` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.builds.duration` and `kbi.factory.builds.outages`.

## Open Questions

None. DEC-023 resolved the isolation (hardened Docker containers), the runner (a separate service) and the library mirror (a Reposilite proxy limited to an approved list).
