# 3. Communication architecture

## What

Communication architecture defines whether interactions exchange immediate requests or asynchronous business events.

## Why

It prevents a caller's completion needs from being confused with work that can proceed independently.

## Where

It applies at service-to-service and external integration boundaries, including HTTP endpoints, message producers, and consumers.

## When

Select the communication architecture according to whether an operation requires a synchronous response or an asynchronous workflow. Determine whether the caller needs an immediate result or can observe completion later.

| Architecture | Use case | Interaction |
|---|---|---|
| Request-Response Architecture | Synchronous operations | A caller sends a request and waits for a response from the receiving service |
| Event-Driven Architecture | Asynchronous workflows | A producer publishes an event that consumers process independently |

## How

### Request-Response Architecture

Use request-response when the caller needs an immediate result to continue, such as retrieving data or submitting an operation that returns its outcome. Define explicit request and response contracts, timeouts, and error handling.

### Event-Driven Architecture

Use events to communicate business facts and trigger workflows that can proceed asynchronously. Define event contracts and account for duplicate delivery, processing failures, ordering requirements, and eventual consistency.

## Trade-offs

Request-response provides direct feedback but couples availability and latency; events decouple processing but add ordering, duplicate, and consistency concerns.

## Anti-patterns

Returning acceptance as if work has completed, adding asynchronous hops to an operation that needs an immediate answer, and ignoring duplicate events.

## Verification

Verify request and response contracts and deadlines; for event flows, exercise duplicate delivery, delayed processing, failure recovery, and eventual outcomes.

Request-response contracts are OpenAPI documents and event contracts are AsyncAPI
documents under `services/<name>/api/`. Spectral validates both, and breaking changes
fail unless they ship as a new major-version document or a decided record approves them
([DEC-002](../decisions/DEC-002-vulnerability-and-api-compatibility-gates.md),
[DEC-003](../decisions/DEC-003-architecture-fitness-functions.md)). AsyncAPI payload
schema changes are reported for review, because the comparison tool does not classify
them. See the [architecture registry](05-architecture-verification.md).
