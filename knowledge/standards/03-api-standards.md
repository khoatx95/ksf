# 3. API standards

## What

API standards define the contracts and conventions of HTTP interfaces.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address inconsistent semantics, ambiguous payloads, unsafe duplicate requests, and undocumented compatibility changes.

## Where

Apply them to controllers, API descriptions, request validation, serialization, error responses, and client-facing contracts.

## When

Use them for HTTP APIs in the relevant service profile and for changes affecting existing consumers.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| REST conventions | Consistent resource-oriented API design |
| RFC 9110 | HTTP methods, status codes and semantics |
| OpenAPI | API contract and documentation |
| RFC 9457 | Standardized API error responses |
| RFC 8259 | JSON data format |
| API versioning | Backward compatibility |
| Pagination conventions | Consistent collection responses |
| Idempotency conventions | Prevent duplicate operations |
| Request validation | Validate incoming data |
| Date and time conventions | Consistent timestamp representation |

RFC 9457 replaces RFC 7807 for standardized HTTP error responses. [RFC Editor](https://www.rfc-editor.org/rfc/rfc9457).

Common tools: Spring MVC, Springdoc OpenAPI, Jakarta Validation, Spectral.

## Trade-offs

Consistent contracts simplify clients; versioning and compatibility support add migration work and constrain unilateral changes.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Mixing pagination or version resolution rules within one contract, documenting a different payload from the implementation, and exposing internal errors.

## Verification

Validate API descriptions and representative requests, errors, pagination, idempotency, and compatibility with affected consumers.
