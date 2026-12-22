# 10. Security and observability patterns

## What

Security and observability patterns provide access enforcement and operational evidence.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address unauthorized access, lost execution context, and inability to diagnose distributed behavior safely.

## Where

Apply them at identity and trust boundaries, tenant-aware data access, secret handling, and telemetry pipelines.

## When

Use them when a service authenticates callers, evaluates access, or needs evidence of runtime behavior.

## How

| Pattern | Purpose |
|---|---|
| RBAC | Role-based authorization |
| ABAC | Attribute-based authorization |
| Policy Enforcement Point | Centralize access enforcement |
| Token-Based Authentication | Authenticate using access tokens |
| Token Relay | Forward access tokens to downstream services |
| Token Exchange | Obtain tokens for different service audiences |
| Tenant Isolation | Prevent cross-tenant data access |
| Secret Rotation | Replace credentials safely |
| Correlation ID | Associate related operations |
| Distributed Tracing | Trace operations across services |
| Structured Logging | Produce machine-readable logs |
| Health Probes | Report startup, readiness and liveness |
| RED Method | Monitor rate, errors and duration |
| USE Method | Monitor utilization, saturation and errors |

Common technologies: Spring Security, OAuth2, Micrometer, OpenTelemetry, Prometheus and Grafana.

## Trade-offs

Explicit policies and correlated telemetry improve control and diagnosis; they add configuration, resource use, and sensitive-data handling obligations.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Relaying a token without checking its intended audience, trusting client tenant context without enforcement, and emitting credentials or personal data into traces.

## Verification

Test access outcomes and tenant isolation, verify secret lifecycle behavior, and follow representative operations through logs, traces, metrics, and health probes.
