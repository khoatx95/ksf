---
id: PRD-010
title: Automated review
service: factory
status: approved
owner: "@khoatx95"
reviewers:
  - "@khoatx95 (security)"
approvers:
  - "@khoatx95"
approved_at: "2026-12-22"
target_release: "0.10.0"
security_impact: true
data_classification: confidential
related_decisions:
  - DEC-013
  - DEC-022
tags:
  - review
---

# PRD-010: Automated review

## Overview

Adds pipeline step 6: static analysis, security and secret scans, and a test coverage view by business rule. Demonstrable outcome: a passing build with a hard-coded secret or an untested rule returns to the agent, and a reviewer sees the mutation score of each rule.

Depends on: PRD-009.

## Problem Statement

Passing tests do not show that code is safe or that the tests are meaningful, and an agent can delete a test that fails.

## Goals

- Block unsafe code before a person spends time on it.
- Show test gaps and deleted tests to the approver.

## Non-Goals

- The code approval itself (PRD-011).
- Judging code with a model inside the factory.

## Functional Requirements

- **FR-001**: The factory MUST run static analysis, security scanning and secret scanning on every code version that builds.
- **FR-002**: A secret, a security finding of High or Critical severity, a numbered rule with no test and
  a weakly tested rule MUST block: the run returns to the agent with the location and rule. Other
  findings MUST be shown to the approver without blocking.
- **FR-003**: The review MUST list each numbered rule with its mutation score (PIT), marking rules with
  no test or a weak test.
- **FR-004**: The review MUST list every test deleted compared with the base version.
- **FR-005**: The review result MUST be stored with the digest of the reviewed code version.

## Non-Functional Requirements

- **NFR-001**: Review MUST finish within 10 minutes at p95.
- **NFR-002**: A seeded set of secret and injection samples MUST be detected at 100%.
- **NFR-003**: A rule is weakly tested when the tests tagged with it kill less than 60% of the mutants in
  the code they cover. A rule with no test scores 0%.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-002): Every seeded sample produces a finding.
- **AC-002** (Refs: FR-002): A blocking finding appears in `get_report` and the run waits for the agent.
- **AC-003** (Refs: FR-002, FR-003, NFR-003): A rule covered only by a test without assertions is listed as weak, a rule with no
  test is listed as untested, and both return the run to the agent.
- **AC-004** (Refs: FR-004, FR-005, NFR-001): Deleting a test shows it in the stored review of that exact version.

## Rollout and Metrics

Ship behind the `factory.features.review` feature flag, default off. Roll back by turning the flag off; database migrations are add-only, so a rollback keeps the data. Track `kbi.factory.reviews.findings`.

## Open Questions

None. DEC-022 resolved the blocking findings (secrets, High and Critical security findings, rules with no test or a weak test) and what makes a test weak (mutation score below 60%).
