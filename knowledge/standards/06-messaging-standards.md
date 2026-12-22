# 6. Messaging standards

## What

Messaging standards define asynchronous contracts, delivery behavior, and schema evolution.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address incompatible producers and consumers, ambiguous acknowledgment, duplicate effects, and unmanaged failed messages.

## Where

Apply them at event definitions, schemas, broker channels, producers, consumer handlers, and retry or dead-letter paths.

## When

Use them for services that publish or consume messages, scoped to each channel and operation.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| AsyncAPI | Asynchronous API contracts |
| CloudEvents | Common event envelope format |
| Apache Avro / JSON Schema / Protobuf | Message schema definition |
| Channel naming conventions | Consistent topic and queue names |
| Event naming conventions | Consistent event identification |
| Schema evolution conventions | Backward compatibility |
| Delivery semantics | Define delivery guarantees |
| Retry conventions | Handle temporary failures |
| Dead-letter conventions | Handle unrecoverable failures |
| Message idempotency | Prevent duplicate side effects |
| Message ordering conventions | Define ordering guarantees |

Common tools: Kafka, RabbitMQ, Schema Registry, Spring Cloud Stream.

## Trade-offs

Shared contracts enable independent evolution; stronger delivery and ordering guarantees add coordination, state, and processing constraints.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Claiming a delivery guarantee without defining its boundary, allowing breaking schemas under a compatibility policy, and continuing after a failed ordered message without a decision.

## Verification

Check schema compatibility and contracts, then exercise duplicates, ordering, acknowledgment boundaries, retry exhaustion, and replay.
