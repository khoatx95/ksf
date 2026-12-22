# 8. Testing principles

## What

Testing principles define how verification demonstrates behavior and remains dependable.

## Why

They address fragile tests, undetected integration failures, regressions, and misleading evidence of correctness.

## Where

Apply them in unit, integration, contract, end-to-end, concurrency, and failure-path test suites.

## When

Use them when changing behavior, fixing a defect, or selecting the verification needed for a release.

## How

| Principle | Implementation |
|---|---|
| Testability by Design | Decouple business logic from infrastructure |
| Test Behavior, Not Implementation | Verify business outcomes |
| Testing Pyramid | Unit, integration and end-to-end tests |
| Deterministic Testing | Avoid unpredictable test dependencies |
| Test Isolation | Independent test data and execution |
| Production-like Testing | Testcontainers for PostgreSQL, Kafka and Redis |
| Contract Testing | Verify inter-service compatibility |
| Failure-path Testing | Test retries, timeouts and dependency failures |
| Concurrency Testing | Detect race conditions and inconsistent updates |
| Regression Prevention | Add tests for discovered defects |

## Trade-offs

Broader and more realistic tests increase confidence; they also consume time and infrastructure and can be harder to isolate.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#testing-and-delivery).

## Anti-patterns

Testing private implementation details, sharing mutable test state, substituting coverage for assertions, and ignoring failure paths.

## Verification

Check that tests assert meaningful outcomes, fail when behavior is wrong, run independently, and cover the affected contracts and risks.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
