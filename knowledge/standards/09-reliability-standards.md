# 9. Reliability standards

## What

Reliability standards define measurable failure-handling, capacity, shutdown, and recovery policies.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address unbounded waiting, unsafe retries, cascading overload, and recovery expectations that the system cannot meet.

## Where

Apply them to service clients, admission controls, execution pools, deployment lifecycle, and disaster-recovery procedures.

## When

Use them when an operation depends on remote resources or must satisfy explicit availability and recovery targets.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| Timeout policies | Bound operation duration |
| Retry policies | Recover from transient failures |
| Circuit breaker policies | Limit cascading failures |
| Rate limiting policies | Control request throughput |
| Concurrency limiting policies | Control simultaneous operations |
| Backpressure policies | Protect downstream resources |
| Graceful shutdown | Minimize interrupted operations |
| Availability targets | Define expected uptime |
| RPO and RTO | Define disaster recovery objectives |
| Resource isolation | Limit failure propagation |

Common tools: Resilience4j, Spring Boot Actuator, Kubernetes, Redis.

## Trade-offs

Protective limits bound failure impact; they may reject work, consume reserve capacity, or slow recovery and must fit the service contract.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Configuring attempts independently of the overall deadline, retrying unsafe operations, and allowing the platform to terminate before the agreed drain period.

## Verification

Test configured deadlines and aggregate retry budgets, inject overload and failures, and exercise shutdown and recovery against the applicable targets.
