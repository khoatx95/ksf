# DEC-023: Build sandbox and library mirror of the factory

## What

The isolation technology, the runner service and the library mirror of
[PRD-009](../../docs/prd/PRD-009-build-sandbox.md).

- Status: decided
- Conflict / relationship IDs: none (technology choices)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

The factory runs code that nobody has read. The Docker socket gives control of its host. The local
machine runs Docker Desktop on macOS with the `runc` runtime.

## Where

A new service, `services/sandbox-runner`, and its local deployment.

## When

From PRD-009. Revisit the isolation before the factory runs builds for people who are not trusted
with the host, or when a hosted Linux environment exists.

## How

### Recommendation and question

- **Q1. Isolation:** hardened Docker containers (recommended), gVisor required, or microVMs.
- **Q2. Runner:** a separate service (recommended), or inside `factory`.
- **Q3. Mirror:** a Reposilite proxy limited to an approved list (recommended), an offline snapshot, or
  Nexus.

### User decision

The user instructed on 2026-12-22: "Ask me to answer open question for prd 004-014 including from
prd 002 then approve all of them". The answers given in that conversation:

- **Q1: hardened Docker containers**, with a configurable runtime so that a Linux host can use gVisor.
- **Q2: a separate service**, the only one with the Docker socket.
- **Q3: a Reposilite proxy of Maven Central** limited to an approved list in the repository; the
  operator approves a library by pull request.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Hardened Docker | Runs on this machine | Builds share the kernel of the Docker virtual machine | PRD-009 FR-001 |
| Q2 Separate service | The factory never controls the host | A second service with its own checks and delivery | PRD-009 FR-007 |
| Q3 Proxy with a list | Libraries are added without a new image | One more container; the list needs care for transitive libraries | PRD-009 FR-002, FR-003 |

## Anti-patterns

- Mounting the Docker socket into `factory` or into a build container.
- Running a build as privileged, or with a route to anything but its database and the mirror.

## Verification

PRD-009 records the choices. Its implementation tests that a build has no credential, no capability
and no other network route, and that the factory container has no Docker socket.
