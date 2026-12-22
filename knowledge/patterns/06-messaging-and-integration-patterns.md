# 6. Messaging and integration patterns

## What

Patterns for communication between services, especially asynchronous processing.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address mismatched formats, independent processing speeds, failed messages, and multi-step integration flows.

## Where

Apply them at producers, broker channels, consumer groups, handlers, and message-processing pipelines.

## When

Use them when asynchronous communication or message transformation serves a concrete integration requirement.

## How

| Pattern | Purpose |
|---|---|
| Publish–Subscribe | Distribute events to independent subscribers |
| Competing Consumers | Distribute workload among consumers |
| Producer–Consumer | Decouple production from processing |
| Request–Reply | Request a response through messaging |
| Message Router | Route messages based on conditions |
| Message Filter | Discard irrelevant messages |
| Message Translator | Transform message formats |
| Message Enricher | Add information to messages |
| Splitter | Split one message into multiple messages |
| Aggregator | Combine multiple related messages |
| Dead Letter Queue | Isolate failed messages |
| Retry Topic | Schedule asynchronous retries |
| Claim Check | Store large payloads externally |
| Fan-out | Distribute messages to multiple destinations |
| Fan-in | Collect messages from multiple sources |

```mermaid
flowchart TD
    producer["Webhook Producer"] --> topic["Kafka Topic"]
    topic --> groupA["Consumer Group A"]
    topic --> groupB["Consumer Group B"]
    groupA --> worker1["Worker 1"]
    groupA --> worker2["Worker 2"]
    groupB --> worker3["Worker 3"]
```

Publish–Subscribe and Competing Consumers combined in Kafka. Workers within group A share the workload; group B is an independent subscriber.

## Trade-offs

Decoupled processing supports independent consumers; it adds delivery, ordering, replay, and operational responsibilities.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Assuming all consumers see the same order, retrying indefinitely, losing correlation during transformation, and leaving dead-letter messages without recovery ownership.

## Verification

Verify routing and schema contracts, duplicate and out-of-order handling, partial batch failure, and retry or dead-letter replay.
