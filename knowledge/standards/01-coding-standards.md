# 1. Coding standards

## What

Coding standards define agreed conventions and checks for Java source and dependencies.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address inconsistent formatting, ambiguous APIs, null-related defects, and uneven dependency versions.

## Where

Apply them in source files, package layouts, build configuration, editor settings, and code-review or CI checks.

## When

Use them for Java modules covered by the selected project or service profile.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| Google Java Style | Consistent Java code formatting |
| Naming conventions | Consistent naming across components |
| Package conventions | Predictable source code organization |
| Javadoc conventions | Document public interfaces |
| Static code analysis | Detect bugs and code smells |
| Null-safety conventions | Prevent unexpected null values |
| Exception handling conventions | Consistent exception management |
| Dependency management | Consistent library version management |

Common enforcement tools: Checkstyle, Spotless, PMD, SpotBugs and SonarQube.

## Trade-offs

Consistent conventions reduce review friction; overlapping analyzers and overly broad rules can produce noise and maintenance work.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Running conflicting formatters, suppressing findings without rationale, and assuming a tool's presence establishes code correctness.

## Verification

Run the selected formatter and analyzers with the approved configuration, inspect relevant findings, and verify public contracts and dependency alignment.
