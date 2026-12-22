# 7. Resilience patterns

## What

Patterns for preventing failures from spreading throughout the system.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address slow dependencies, retry amplification, resource exhaustion, and failures spreading between workloads.

## Where

Apply them around outbound calls, inbound admission, queues, worker pools, and optional capabilities.

## When

Use them where dependency failure or workload pressure threatens the operation's required behavior.

## How

| Pattern | Purpose | Implementation |
|---|---|---|
| Circuit Breaker | Stop calls to unhealthy dependencies | Resilience4j |
| Retry | Recover from transient failures | Resilience4j |
| Exponential Backoff | Gradually increase retry intervals | Retry configuration |
| Jitter | Prevent synchronized retry storms | Randomized delay |
| Timeout | Bound dependency waiting time | HTTP client timeout |
| Bulkhead | Isolate resource consumption | Semaphore, thread pool |
| Rate Limiter | Limit operations per time window | Redis, Resilience4j |
| Concurrency Limiter | Limit simultaneous operations | Semaphore |
| Fallback | Provide alternative behavior | Cached response |
| Backpressure | Regulate incoming workload | Bounded queue, Kafka pause |
| Load Shedding | Reject excess workload | HTTP 429 or 503 |
| Graceful Degradation | Maintain essential functionality | Disable optional features |

```mermaid
flowchart TD
    request["Incoming Request"] --> rate["Rate Limiter"]
    rate --> concurrency["Concurrency Limiter"]
    concurrency --> circuit["Circuit Breaker"]
    circuit --> external["External Service"]
```

One possible composition of resilience patterns for outbound API calls. Ordering depends on the desired behavior.

## Trade-offs

Limits and isolation protect capacity; they can reject work, reserve idle resources, or increase latency during recovery.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Nesting retries without an aggregate budget, choosing wrapper order accidentally, blocking capacity during long backoffs, and returning success for an uncompleted business action.

## Verification

Inject failures and overload, inspect wrapper order and total deadlines, and verify admission, recovery, and fallback behavior against the business contract.
