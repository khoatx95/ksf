# DEC-026: Factory resilience pattern composition

## What

Decide how `factory` may combine Retry, Circuit Breaker, Rate Limiter and Timeout.

- Status: decided
- Conflict / relationship IDs: PAT-016, PAT-018, PAT-021
  ([pattern compatibility](../patterns/12-pattern-conflicts.md))
- Opened: 2026-12-23
- Decided: 2026-12-23
- Decision maker: user
- Supersedes / superseded by: none

## Why

The PRD-004 change declares `resilience/circuit-breaker`, `resilience/rate-limiter` and
`resilience/timeout` next to the already declared `resilience/retry`. These pairs are
conditional relationships, and the policy gate requires a decided record for each
([DEC-005](DEC-005-pattern-enforcement.md) Q5). Until then the `policies` check fails.

## Where

`services/factory`, its [architecture declaration](../../services/factory/architecture.json)
and these operations:

| Operation | Retry | Circuit breaker | Rate limiter | Timeout |
|---|---|---|---|---|
| Provisioning a project scope in the identity provider | none | yes | none | connect 2 s, read 3 s per request |
| Requests to the MCP endpoint | none | none | per client address and minute | none declared here |
| A job step of a run | at most 3 attempts, 2 s apart | none | none | at most 20 minutes per step |
| Object storage calls | the AWS SDK default | none | none | 30 s per attempt, 60 s per call |

## When

Before the `policies` check can pass for the PRD-004 change.

## How

- **Option A (recommended): accept the composition above.** No operation has both a retry
  and a circuit breaker (PAT-016). The rate limiter admits inbound requests only, so no
  retry consumes its permits (PAT-018). Where retry and timeout meet (PAT-021), the storage
  call has a total deadline of 60 s that includes its attempts, and a job step is bounded
  by its attempt count and per-step limit.
- **Option B: as A, and add one total deadline for a job step across its attempts.** This
  is new behavior with its own tests.

Question: do you accept option A, or do you want a total deadline across job attempts
(option B)?

Condition for either option: a retry around the identity provider call, or a rate limiter
on an outbound call, needs a new decision.

### User decision

The user accepted option A, the recommended one, on 2026-12-23. No further rationale was
given. The condition above applies.

```pattern-decision
{"service": "factory", "relationship": "PAT-016"}
```

```pattern-decision
{"service": "factory", "relationship": "PAT-018"}
```

```pattern-decision
{"service": "factory", "relationship": "PAT-021"}
```

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A | No behavior change | A job step can take about an hour over three attempts | Meets PAT-016, PAT-018 and PAT-021 as scoped above |
| B | One stated limit for a step | New code, tests and a setting | Also gives PAT-021 one total deadline for jobs |

## Anti-patterns

- Removing the declarations to silence the gate while the code still uses the patterns.
- Reading this record as approval for other combinations or services.

## Verification

The record holds a `pattern-decision` block for each relationship. Cite it for each in `patternDecisions` in the factory's `architecture.json`, and run
`./scripts/check-policies.sh` and `python3 scripts/check-docs.py`.
