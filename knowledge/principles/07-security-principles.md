# 7. Security principles

## What

Security principles define how services protect identity, access, secrets, and sensitive data.

## Why

They address unauthorized actions, tenant data exposure, unsafe input handling, and leaked credentials.

## Where

Apply them at trust boundaries, authorization checks, data access, configuration, transport, and audit pipelines.

## When

Use them when exposing a capability, handling sensitive information, or changing permissions and dependencies.

## How

| Principle | Implementation |
|---|---|
| Secure by Default | Deny access unless explicitly authorized |
| Least Privilege | Minimum permissions for users and services |
| Defense in Depth | Multiple independent security controls |
| Zero Trust | Authenticate and authorize across trust boundaries |
| Separation of AuthN and AuthZ | Spring Security authentication and authorization |
| Secrets Management | Never hardcode credentials |
| Data Confidentiality | TLS and encryption at rest where required |
| Tenant Isolation | Enforce tenant-scoped data access |
| Input Sanitization | Prevent injection attacks |
| Dependency Security | Scan third-party libraries |
| Security Auditability | Record sensitive operations without exposing secrets |

## Trade-offs

Layered controls reduce exposure; they introduce configuration, operational, and latency costs that must fit the required protection.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#security).

## Anti-patterns

Granting broad access by default, trusting tenant identifiers without access checks, embedding secrets, and recording sensitive values in logs.

## Verification

Verify denied as well as permitted actions, tenant boundaries, secret handling, input defenses, and the relevant dependency checks.

The [security quality gates](../standards/16-security-gates.md) define the security rules and their checks.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
