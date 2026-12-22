# 9. Observability principles

## What

Observability principles define the evidence needed to understand service and business behavior.

## Why

They address failures that cannot be diagnosed, missing request context, and telemetry that does not support decisions.

## Where

Apply them in logs, metrics, traces, health endpoints, alerts, and business outcome reporting.

## When

Use them while implementing a feature, defining service objectives, or investigating operational gaps.

## How

| Principle | Implementation |
|---|---|
| Observable by Design | Include telemetry during implementation |
| Structured Logging | JSON logs with contextual fields |
| Distributed Tracing | OpenTelemetry and trace propagation |
| Correlation | Trace ID, request ID and event ID |
| Actionable Metrics | Latency, throughput, errors and saturation |
| Health Awareness | Actuator liveness and readiness endpoints |
| Business Observability | Monitor business outcomes as well as infrastructure |
| SLO-driven Monitoring | Define service-level objectives |
| Sensitive Data Protection | Exclude secrets and sensitive information from telemetry |

## Trade-offs

Rich telemetry improves diagnosis; collection and retention consume resources and can expose sensitive data.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#observability).

## Anti-patterns

Logging everything, using unbounded metric labels, reporting only infrastructure health, and collecting signals without an operational question.

## Verification

Trace representative requests across boundaries, validate metric and health behavior, test alert conditions, and inspect telemetry for sensitive fields.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
