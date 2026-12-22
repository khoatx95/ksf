# 10. DevOps and delivery principles

## What

DevOps and delivery principles define how software and infrastructure are built, promoted, and recovered.

## Why

They address unreproducible environments, deployment drift, risky releases, and ineffective rollback.

## Where

Apply them in source control, build pipelines, artifact stores, infrastructure definitions, and deployment runtimes.

## When

Use them when setting up delivery, releasing changes, or preparing recovery procedures.

## How

| Principle | Implementation |
|---|---|
| Everything as Code | Infrastructure, pipelines and configuration |
| Build Once, Deploy Anywhere | Promote the same immutable artifact |
| Continuous Integration | Automated build and verification |
| Continuous Delivery | Repeatable deployment processes |
| Immutable Infrastructure | Replace rather than manually modify deployments |
| GitOps | Git-managed declarative desired state |
| Shift Left | Detect quality and security issues early |
| Progressive Delivery | Canary and blue-green deployments |
| Rollback Readiness | Maintain safe recovery mechanisms |
| Graceful Shutdown | Complete or safely interrupt in-flight work |
| Environment Parity | Minimize development and production differences |

## Trade-offs

Repeatable and progressive delivery improves control; automation and compatibility across rollout stages require maintenance and testing.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#testing-and-delivery).

## Anti-patterns

Rebuilding artifacts for each environment, manually changing deployed infrastructure without reconciliation, and assuming rollback works after an incompatible migration.

## Verification

Verify artifact identity across stages, deployment reproducibility, readiness and shutdown behavior, and the applicable rollback or recovery procedure.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
