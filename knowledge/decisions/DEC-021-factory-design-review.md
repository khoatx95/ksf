# DEC-021: Design submission, console and approval of the factory

## What

Choices for [PRD-005](../../docs/prd/PRD-005-requirements-and-design-stages.md) and
[PRD-006](../../docs/prd/PRD-006-console-and-design-approval.md).

- Status: decided
- Conflict / relationship IDs: none (product and technology choices)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

The schema format, the effect of open questions, the console technology, the passkey verifier and
self-approval were open. Production code keeps no HTTP session
([DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K30 Q2).

## Where

`services/factory` and the web console.

## When

From PRD-005. Revisit self-approval when a project is shared by a team.

## How

### Recommendation and question

- **Q1. Database schema:** Flyway SQL files (recommended), a neutral model, or both.
- **Q2. Unanswered open questions:** the approver accepts each (recommended), they block, or they are
  only shown.
- **Q3. Console:** React with PKCE (recommended), Angular with PKCE, or Thymeleaf.
- **Q4. Passkey:** Keycloak (recommended), or the factory.
- **Q5. May the person who started a run approve it?** Yes (recommended), never, or a project setting.

### User decision

The user instructed on 2026-12-22: "Ask me to answer open question for prd 004-014 including from
prd 002 then approve all of them". The answers given in that conversation:

- **Q1: PostgreSQL Flyway migration files.**
- **Q2: they block approval.** Not the recommended acceptance by the approver.
- **Q3: a React and TypeScript single-page application** with PKCE and bearer tokens.
- **Q4: the factory** verifies the passkey, with the challenge bound to the approved digest. Not the
  recommended Keycloak step-up.
- **Q5: yes**, if that person holds the approver role.

Conditions that follow from Q4: the factory stores only public credential data, keeps no HTTP
session (challenges are stored in the database and used once), and lets a passkey be registered or
removed only after an authentication at most 5 minutes old, never with an agent token. Without that
last condition a stolen token could register its own passkey and approve.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 SQL files | Used directly by scaffolding; additive rule applies | Tied to PostgreSQL | PRD-005 FR-002 |
| Q2 Block | No design is approved on an unanswered question | The agent resubmits the spec for each round of answers | PRD-006 FR-008 |
| Q3 React | No session; no rule change | A Node build and TypeScript checks to add | PRD-006 FR-001 |
| Q4 Factory | The assertion covers the exact digest | Security code and credential storage to build | PRD-006 FR-004, FR-005 |
| Q5 Yes | Works for one person | No separation of duties unless the second approver is required | PRD-006 FR-010 |

## Anti-patterns

- Accepting an assertion whose challenge is not bound to the digest being approved.
- Letting an agent token register a passkey or approve.

## Verification

PRD-005 and PRD-006 record the choices and their acceptance criteria. Their implementations test a
fresh, a stale and a replayed assertion, one for another digest, and registration with an agent token.
