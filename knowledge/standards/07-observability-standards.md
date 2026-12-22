# 7. Observability standards

## What

Observability standards define consistent telemetry, propagation, health, and alerting conventions.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address disconnected diagnostics, ambiguous signal names, unsafe logging, and service objectives without evidence.

## Where

Apply them to instrumentation, logging configuration, tracing propagation, metrics, probes, dashboards, and alerts.

## When

Use them when operating services and defining the evidence needed for the applicable reliability targets.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| OpenTelemetry | Standardized telemetry collection |
| W3C Trace Context | Distributed trace propagation |
| Structured logging | Machine-readable logs |
| Logging level conventions | Consistent log severity |
| Correlation ID conventions | Track related operations |
| Metric naming conventions | Consistent metric identification |
| Health check conventions | Monitor application health |
| SLI / SLO conventions | Measure service reliability |
| Alerting conventions | Detect operational problems |

Common tools: Spring Boot Actuator, Micrometer, Prometheus, Grafana, OpenTelemetry.

## Trade-offs

Standard telemetry improves correlation and operations; sampling, cardinality, storage, and privacy require explicit limits.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Logging full sensitive requests, using unlimited metric dimensions, making liveness depend on every remote service, and alerting on signals without actionable meaning.

## Verification

Inspect representative emitted telemetry, verify context propagation and probe behavior, and check alert conditions, cardinality, masking, and retention.
