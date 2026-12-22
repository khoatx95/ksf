# 11. Software Factory principles

## What

Software factory principles govern the reusable assets and processes used to produce services.

## Why

They address inconsistent project setup, repeated manual work, weak traceability, and unclear ownership of automated decisions.

## Where

Apply them to templates, shared libraries, developer workflows, quality gates, documentation, and decision records.

## When

Use them when creating factory capabilities or refining them from project and production feedback.

## How

| Principle | Purpose |
|---|---|
| Standardization | Consistent engineering practices across projects |
| Reusability | Shared starters, libraries and templates |
| Automation First | Minimize repetitive manual engineering work |
| Self-Service | Engineers can provision and deploy services independently |
| Golden Path | Provide a recommended production-ready implementation |
| Policy as Code | Automatically enforce engineering rules |
| Quality Gates | Prevent noncompliant software from progressing |
| Documentation as Code | Version documentation alongside source code |
| Traceability | Connect requirements, code, tests and deployments |
| Continuous Improvement | Refine standards using production feedback |
| Human Accountability | Maintain human ownership of engineering decisions |

## Trade-offs

Standardization and reuse reduce repeated effort; rigid templates and shared components can constrain local needs and independent evolution.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#testing-and-delivery).

## Anti-patterns

Automating a process before understanding its requirements, enforcing every recommendation everywhere, and treating generated output as a substitute for human accountability.

## Verification

Exercise representative generated services, verify their applicable gates and traceability, and check that exceptions and ownership are recorded.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
