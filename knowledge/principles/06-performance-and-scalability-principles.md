# 6. Performance and scalability principles

## What

Performance and scalability principles guide how a service uses resources under changing load.

## Why

They address bottlenecks, saturation, tail latency, and optimizations unsupported by measurements.

## Where

Apply them along admission control, application execution, caches, connection pools, and downstream dependencies.

## When

Use them when defining capacity targets, investigating measured bottlenecks, or changing scaling behavior.

## How

```mermaid
flowchart TD
    incoming["Incoming Requests<br/>Admission control"] --> rate["Rate Limiter<br/>Control requests per second"]
    rate --> concurrency["Concurrency Limiter<br/>Control in-flight requests"]
    concurrency --> application["Application Processing<br/>Bounded threads, queues and pools"]
    application --> downstream["Database / External Services<br/>Protect downstream capacity"]
```

Example of resource protection across a synchronous request-processing pipeline.

| Principle | Implementation |
|---|---|
| Measure Before Optimizing | Profiling and load testing |
| Bounded Resource Usage | Limit threads, connections, queues and memory |
| Capacity Awareness | Understand downstream processing limits |
| Horizontal Scalability | Stateless replicas and Kubernetes HPA |
| Cache Strategically | Redis and Caffeine |
| Minimize Network Calls | Batch requests and reuse connections |
| Asynchronous Processing | Move noncritical work outside the request path |
| Load Shedding | Reject excess workloads safely |
| Avoid Hotspots | Distribute keys and workloads |
| Tail Latency Awareness | Monitor p95 and p99, not only averages |
| Performance Regression Prevention | Automated performance testing |

## Trade-offs

Caching, batching, and asynchronous work can improve capacity; they may add staleness, waiting time, and resource cost.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#performance-and-scalability).

## Anti-patterns

Unbounded queues or pools, optimizing averages while ignoring tail latency, and increasing replicas without checking aggregate downstream demand.

## Verification

Compare measured latency, throughput, errors, and saturation with the applicable targets under representative load and overload.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
