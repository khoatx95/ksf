# 8. Testing standards

## What

Testing standards define the expected verification scopes, conventions, and evidence for changes.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address inconsistent coverage of behavior, unreliable test data, and release confidence based on incomplete checks.

## Where

Apply them in test code, fixtures, environment setup, build pipelines, and release gates.

## When

Select them according to the changed behavior, integrations, failure risks, and service profile.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| Unit testing conventions | Validate isolated components |
| Integration testing conventions | Validate component interactions |
| Contract testing conventions | Validate service compatibility |
| End-to-end testing conventions | Validate business workflows |
| Architecture testing | Validate architectural constraints |
| Performance testing | Validate system capacity |
| Security testing | Detect vulnerabilities |
| Code coverage requirements | Measure testing completeness |
| Test naming conventions | Improve test readability |
| Test data management | Ensure repeatable tests |

Common tools: JUnit, Mockito, AssertJ, Testcontainers, ArchUnit, Pact, WireMock, k6.

Integration testing conventions are detailed by the
[integration test catalog](15-integration-tests.md): 181 rules selected by the
capabilities a service declares, each verified by a tagged `*IT` test that must run and
pass ([DEC-007](../decisions/DEC-007-integration-tests.md)).

## Trade-offs

Required checks improve consistency; realistic environments and broad suites consume pipeline time and maintenance effort.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Equating coverage with correctness, requiring every slow suite at every stage without a risk basis, and allowing test data dependencies to make outcomes order-sensitive.

## Verification

Review assertions and risk coverage, verify test independence and repeatability, and confirm required suites provide evidence at the agreed delivery stage.
